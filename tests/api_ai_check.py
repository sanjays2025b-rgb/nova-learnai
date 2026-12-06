#!/usr/bin/env python3
"""API test of the teacher's AI check: it runs each chosen model through N.O.V.A. LearnAI's real tasks, scores and times
them, and recommends a model. The fake AI plays two models: qwen3:4b does the tasks well, qwen3:8b doesn't (in hosted mode:
qwen/qwen3.8-27b and openai/gpt-oss-120b).
Needs a running backend on a TEST database, configured to use the fake AI (see tests/README.md)."""
import sys
import time

from config import ai_models
from helpers import call, register

results = []


def check(name, cond, detail=''):
    results.append(bool(cond))
    print(('PASS ' if cond else 'FAIL ') + name + ('' if cond else f'  -> {str(detail)[:800]}'))


t, _ = register('Tara Checker', 'TEACHER')
GOOD, WEAK, HOSTED = ai_models(t)
st, _ = register('Sid Checker', 'STUDENT')

s, b = call('GET', '/api/teacher/ai-check', t)
o = b.get('data', {})
check('overview lists installed models with their size, the tasks and the settings',
      s == 200 and o['available'] and {m['name'] for m in o['models']} == {WEAK, GOOD}
      and (HOSTED or any(m['parameterSize'] == '4.0B' for m in o['models'])) and len(o['tasks']) == 5
      and o['parallelJobs'] >= 1 and (o['provider'] != 'ollama') == HOSTED, o)

s, b = call('POST', '/api/teacher/ai-check', t, json={'models': ['llama-not-installed']})
check('a model that is not installed is refused', s == 400 and 'not installed' in b['error']['message'], (s, b))
s, b = call('POST', '/api/teacher/ai-check', t, json={'models': []})
check('choosing no model is refused', s == 400, (s, b))
s, b = call('GET', '/api/teacher/ai-check', st)
check('students cannot use the AI check (403)', s == 403, (s, b))

s, b = call('POST', '/api/teacher/ai-check', t, json={'models': [WEAK, GOOD]})
run = b.get('data', {})
check('a check of two models starts', s == 202 and run.get('status') == 'RUNNING' and len(run['models']) == 2, (s, b))
s2, b2 = call('POST', '/api/teacher/ai-check', t, json={'models': [GOOD]})
check('only one check runs at a time (409)', s2 == 409, (s2, b2))

for _ in range(180):
    s, b = call('GET', f"/api/teacher/ai-check/runs/{run['id']}", t)
    run = b['data']
    if run['status'] == 'DONE':
        break
    time.sleep(1)
check('the check finishes', run['status'] == 'DONE', run)
by = {m['model']: m for m in run['models']}
good, weak = by[GOOD], by[WEAK]
check('the good model passes all 5 tasks', good['passed'] == 5,
      [(x['task'], x['problems']) for x in good['tasks']])
check('the weak model fails the tasks it does badly (refuses maths, gives away quiz answers, short notes, made-up quiz)',
      weak['passed'] == 1 and {x['task'] for x in weak['tasks'] if not x['passed']} == {'quiz', 'notes', 'otherSubject', 'quizLock'},
      [(x['task'], x['problems']) for x in weak['tasks']])
check('every task is timed, with a sample answer to read', all(x['seconds'] > 0 and x['sample'] for x in good['tasks'] + weak['tasks']),
      good['tasks'])
check('model loading is timed separately', good['loadSeconds'] is not None and weak['loadSeconds'] is not None, (good, weak))
check(f'{GOOD} is recommended', run['recommendedModel'] == GOOD and 'passed 5 of 5' in run['recommendation'],
      (run['recommendedModel'], run['recommendation']))
s, b = call('GET', '/api/teacher/ai-check', t)
check('the overview shows the last check', b['data']['lastRun']['id'] == run['id'], b['data'].get('lastRun'))

passed = sum(results)
print(f'\n{passed}/{len(results)} checks passed')
sys.exit(0 if passed == len(results) else 1)
