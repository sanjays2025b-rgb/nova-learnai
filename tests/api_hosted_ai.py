#!/usr/bin/env python3
"""API test of the hosted AI connection used on the public server (AI_PROVIDER=openai, e.g. Groq's free plan):
answers, streaming and JSON through an OpenAI-style API, falling back to the second model when the first one's free
limit is used up, and a clear message when every model is used up.
Needs the backend started in hosted mode against the fake AI:
    AI_PROVIDER=openai OPENAI_BASE_URL=http://127.0.0.1:11434/v1 OPENAI_API_KEY=test-key
(see tests/README.md). Skipped when the backend uses Ollama."""
import json
import sys

import requests

from config import API, FAKE_AI
from helpers import H, call, seed_marks_class

results = []


def check(name, cond, detail=''):
    results.append(bool(cond))
    print(('PASS ' if cond else 'FAIL ') + name + ('' if cond else f'  -> {str(detail)[:600]}'))


def ask(token, body):
    r = requests.post(API + '/api/teacher/assistant/chat', json=body, stream=True, timeout=90,
                      headers={**H(token), 'Accept': 'application/x-ndjson, text/event-stream;q=0.9, application/json;q=0.5'})
    events = [json.loads(line) for line in r.iter_lines(decode_unicode=True) if line]
    return r.status_code, events


def limit(model, on):
    requests.get(f'{FAKE_AI}/limit', params={'model': model, 'on': '1' if on else '0'}, timeout=10)


def calls():
    return requests.get(FAKE_AI + '/calls', timeout=10).json()


c = seed_marks_class()
t, cid = c['teacher_token'], c['course_id']
s, b = call('GET', '/api/teacher/assistant/status', t)
if s == 200 and b['data']['model'] and ':' in b['data']['model']:
    print('SKIP the backend uses Ollama; start it in hosted mode to run this test')
    sys.exit(0)
check('the hosted AI is connected and uses the first configured model',
      s == 200 and b['data']['aiAvailable'] and b['data']['model'] == 'openai/gpt-oss-120b', b)

try:
    s, events = ask(t, {'message': 'Who needs help?', 'courseId': cid})
    reply = events[-1]['data']['message']['content'] if events else ''
    check('chat streams through the hosted API, without the model\'s hidden reasoning',
          s == 200 and [e['event'] for e in events][-1] == 'done' and 'hosted:openai/gpt-oss-120b' in reply
          and 'lowest=Cal Das 25%' in reply and 'hidden reasoning' not in reply, (s, events[-2:]))
    last = [x for x in calls() if x.get('api') == 'openai' and x.get('system', '').startswith('You are NOVA, the teaching')][-1]
    check('answers are capped so one request fits a free plan', last['max_tokens'] == 2048, last)

    # Practice questions use JSON mode
    ann_t = c['students']['Ann'][0]
    conv = call('GET', f'/api/student/assistant/conversation?courseId={cid}', ann_t)[1]['data']
    s, b = call('POST', '/api/student/assistant/practice', ann_t, json={'courseId': cid, 'conversationId': conv['conversationId']})
    p = (b.get('data') or {}).get('practice') or {}
    js = [x for x in calls() if x.get('api') == 'openai' and x.get('format') == 'json']
    check('practice questions come back as JSON from the hosted API',
          s in (200, 201) and len(p.get('options', [])) == 4 and js and js[-1]['max_tokens'] == 4096, (s, b, js[-1:]))

    # First model used up: the second answers
    limit('openai/gpt-oss-120b', True)
    s, events = ask(t, {'message': 'And now?', 'courseId': cid})
    reply = events[-1]['data']['message']['content'] if events else ''
    check("when the first model's free limit is used up, the second model answers",
          s == 200 and 'hosted:qwen/qwen3.8-27b' in reply and events[-1]['event'] == 'done', (s, events[-2:]))
    check('the limited model was tried first',
          any(x.get('limited') == 'openai/gpt-oss-120b' for x in calls()[-3:]), calls()[-3:])

    # Every model used up: a clear message, no made-up answer
    limit('qwen/qwen3.8-27b', True)
    s, events = ask(t, {'message': 'Anything?', 'courseId': cid})
    last_event = events[-1] if events else {}
    check('when every model is used up, the teacher is told when to try again',
          last_event.get('event') == 'error' and last_event['data']['code'] == 'AI_UNAVAILABLE'
          and last_event['data']['message'] == 'The free AI limit is used up for now. Try again in about 8 minutes. '
                                               '(The daily limit resets every 24 hours.)', events)
finally:
    limit('openai/gpt-oss-120b', False)
    limit('qwen/qwen3.8-27b', False)

s, b = call('GET', '/api/teacher/ai-check', t)
names = [m['name'] for m in b['data']['models']]
check('the AI check lists the hosted chat models, configured ones first, without speech models',
      names[:2] == ['openai/gpt-oss-120b', 'qwen/qwen3.8-27b'] and not any('whisper' in n for n in names), names)

print(f'\n{sum(results)}/{len(results)} checks passed')
sys.exit(0 if all(results) else 1)
