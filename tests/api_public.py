#!/usr/bin/env python3
"""Public access: the backend serves the built site on one address, the teacher sign-up code, sign-in and sign-up
limits keyed on the visitor's address (from X-Forwarded-For, as the Cloudflare tunnel sends it), and the chat's
NDJSON stream that tunnels pass through. Needs the backend (TEST database, fake AI) running with FRONTEND_DIST
pointing at a built frontend (npm run build); see tests/README.md. Set CAPI_TEACHER_CODE to the backend's
TEACHER_SIGNUP_CODE if it has one."""
import json
import random
import sys
import time

import requests

from config import API, TEACHER_CODE
from helpers import R, call, seed_code_class

results = []


def check(name, cond, detail=''):
    results.append(bool(cond))
    print(('PASS ' if cond else 'FAIL ') + name + ('' if cond else f'  -> {str(detail)[:400]}'))


def visitor():
    """A made-up visitor address (TEST-NET-2), different on each run so reruns don't hit earlier limits."""
    return f'198.18.{random.randint(0, 255)}.{random.randint(1, 254)}'


def login(username, password, address=None, role='STUDENT'):
    headers = {'X-Forwarded-For': address} if address else {}
    r = requests.post(API + '/api/auth/login', json={'username': username, 'password': password, 'role': role},
                      headers=headers, timeout=30)
    return r.status_code, r.json()


# ---------------------------------------------------------------- the site on the backend's own address
r = requests.get(API + '/', timeout=10)
check('the backend serves the website at /', r.status_code == 200 and '<div id="root">' in r.text
      and r.headers.get('Cache-Control') == 'no-cache', (r.status_code, r.headers, r.text[:200]))
script = next((part.split('"')[0] for part in r.text.split('src="')[1:] if part.startswith('/assets/')), None)
a = requests.get(API + script, timeout=10) if script else None
check('its scripts are JavaScript and cached for good (their names change with each build)',
      a is not None and a.status_code == 200 and a.headers['Content-Type'].startswith('text/javascript')
      and 'immutable' in a.headers.get('Cache-Control', ''), script and a.headers)
w = requests.get(API + '/pyodide/pyodide.asm.wasm', timeout=30)
m = requests.get(API + '/pyodide/pyodide.mjs', timeout=10)
check('the Python runtime is served with the types browsers insist on',
      w.status_code == 200 and w.headers['Content-Type'] == 'application/wasm'
      and m.headers['Content-Type'].startswith('text/javascript'), (w.headers, m.headers))
s = requests.get(API + '/api/student/courses', timeout=10).status_code
p = requests.post(API + '/index.html', timeout=10).status_code
check('the API still needs a sign-in, and site files are read-only', s == 401 and p in (401, 403), (s, p))

# ---------------------------------------------------------------- teacher sign-up code
s, b = call('GET', '/api/auth/options')
required = b['data']['teacherSignupCodeRequired']
check('sign-up options say whether teachers need a code', s == 200 and required == bool(TEACHER_CODE), b)
if TEACHER_CODE:
    def teacher(code):
        body = {'fullName': 'Code Tester', 'username': f'codetest{R}', 'password': 'secret123', 'role': 'TEACHER'}
        if code is not None:
            body['teacherSignupCode'] = code
        return call('POST', '/api/auth/register', json=body)

    s1, b1 = teacher(None)
    s2, b2 = teacher('WRONG-CODE')
    s3, b3 = teacher(' ' + TEACHER_CODE.lower() + ' ')
    check('a teacher account needs the right code (any case)',
          s1 == 403 and b1['error']['code'] == 'TEACHER_SIGNUP_CODE' and 'Enter' in b1['error']['message']
          and s2 == 403 and 'not right' in b2['error']['message'] and s3 == 201, (s1, b1, s2, b2, s3, b3))
    s4, _ = call('POST', '/api/auth/register', json={'fullName': 'Open Student', 'username': f'openstudent{R}',
                                                     'password': 'secret123', 'role': 'STUDENT'})
    check('students never need it', s4 == 201, s4)
else:
    print('NOTE teacher code checks skipped: start the backend with TEACHER_SIGNUP_CODE and set CAPI_TEACHER_CODE '
          'to the same value to include them')

# ---------------------------------------------------------------- sign-in limits per visitor address
user = f'guess{R}'
s, _ = call('POST', '/api/auth/register', json={'fullName': 'Guess Target', 'username': user, 'password': 'secret123',
                                                'role': 'STUDENT'})
assert s == 201
attacker, friend = visitor(), visitor()
codes = [login(user, f'wrong{i}', attacker)[0] for i in range(5)]
s6, b6 = login(user, 'secret123', attacker)
check('after 5 wrong passwords from one address, that address must wait (even with the right password)',
      codes == [401] * 5 and s6 == 429 and b6['error']['code'] == 'TOO_MANY_ATTEMPTS'
      and 'Try again in 15 minutes' in b6['error']['message'], (codes, s6, b6))
s7, _ = login(user, 'secret123', friend)
s8, _ = login(user, 'secret123')
check('the student can still sign in from their own network and from this computer', s7 == 200 and s8 == 200, (s7, s8))

# Guesses spread over many addresses still stop at 20 per username.
spread = f'spread{R}'
call('POST', '/api/auth/register', json={'fullName': 'Spread Target', 'username': spread, 'password': 'secret123',
                                         'role': 'STUDENT'})
codes = [login(spread, f'wrong{i}', visitor())[0] for i in range(20)]
s9, _ = login(spread, 'secret123', visitor())
check('guessing one username from 20 addresses is stopped too', codes == [401] * 20 and s9 == 429, (codes, s9))

# ---------------------------------------------------------------- sign-up limit per visitor address
crowd = visitor()
statuses = []
for i in range(61):
    r = requests.post(API + '/api/auth/register', headers={'X-Forwarded-For': crowd}, timeout=30,
                      json={'fullName': 'Crowd Student', 'username': f'crowd{R}{i}', 'password': 'secret123',
                            'role': 'STUDENT'})
    statuses.append(r.status_code)
check('one address can create 60 accounts an hour (a full class), then must wait',
      statuses[:60] == [201] * 60 and statuses[60] == 429, statuses[-3:])

# ---------------------------------------------------------------- chat as NDJSON (what the browser asks for)
cls = seed_code_class()
st = cls['student_token']
conv = call('GET', f"/api/student/assistant/conversation?courseId={cls['course_id']}", st)[1]['data']
started = time.monotonic()
r = requests.post(API + '/api/student/assistant/chat', stream=True, timeout=60,
                  headers={'Authorization': 'Bearer ' + st, 'Accept': 'application/x-ndjson, text/event-stream;q=0.9'},
                  json={'courseId': cls['course_id'], 'conversationId': conv['conversationId'],
                        'message': 'What does return do?', 'tutorMode': False})
events, first_delta_at = [], None
for line in r.iter_lines(decode_unicode=True):
    if not line:
        continue
    event = json.loads(line)
    events.append(event)
    if event['event'] == 'delta' and first_delta_at is None:
        first_delta_at = time.monotonic() - started
total = time.monotonic() - started
names = [e['event'] for e in events]
check('chat replies stream as one JSON event per line when asked for NDJSON',
      r.headers['Content-Type'].startswith('application/x-ndjson') and names[0] == 'start' and names[-1] == 'done'
      and names.count('delta') >= 5 and 'no-transform' in r.headers.get('Cache-Control', ''),
      (r.headers, names))
check('the first words arrive before the reply is finished', first_delta_at is not None and first_delta_at < total - 0.3,
      (first_delta_at, total))
saved = events[-1]['data']['message']
text = ''.join(e['data']['text'] for e in events if e['event'] == 'delta')
check('the saved reply matches the streamed words', saved['role'] == 'ASSISTANT' and saved['content'] == text.strip(),
      (saved, text[:200]))

print(f'\n{sum(results)}/{len(results)} checks passed')
sys.exit(0 if all(results) else 1)
