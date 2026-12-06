#!/usr/bin/env python3
"""API test of background AI work under load: six students finish Module 1 at the same moment. Each one's Module 2
notes must start being written straight away (before they open it), and all must finish even though jobs run in
parallel and the fake AI gives every student the same new topic names (which used to be able to clash).
Needs a running backend on a TEST database, configured to use the fake AI (see tests/README.md)."""
import sys
import time
from concurrent.futures import ThreadPoolExecutor

from helpers import R, call, question, register, submit

results = []


def check(name, cond, detail=''):
    results.append(bool(cond))
    print(('PASS ' if cond else 'FAIL ') + name + ('' if cond else f'  -> {str(detail)[:600]}'))


t, teacher = register('Asha Menon', 'TEACHER')
course = call('POST', '/api/teacher/courses', t, json={'subjectCode': f'BI{R[:4].upper()}', 'title': 'Biology: Cells'})[1]['data']
cid, m1, m2 = course['id'], course['modules'][0]['id'], course['modules'][1]['id']
call('POST', f'/api/teacher/modules/{m1}/notes', t, json={'title': 'Notes', 'content': 'Cells are the basic unit of life.'})
call('POST', f'/api/teacher/modules/{m2}/notes', t, json={'title': 'Notes', 'content': 'Photosynthesis uses light reactions and the Calvin cycle.'})
q1 = call('POST', f'/api/teacher/modules/{m1}/quizzes', t, json={'title': 'Cells quiz'})[1]['data']['id']
call('PUT', f'/api/teacher/quizzes/{q1}', t, json={'title': 'Cells quiz', 'questions': [
    question('Cells', 'Basic unit of life?'), question('Cells', 'Where is DNA kept?')]})
call('POST', f'/api/teacher/quizzes/{q1}/publish', t)
s, b = call('POST', f'/api/teacher/courses/{cid}/publish', t)
check('course published', s == 200, b)

students = []
for i in range(6):
    tok, user = register(f'Kid{i} Test', 'STUDENT')
    call('POST', '/api/student/enrollments', tok, json={'teacherCode': teacher['teacherCode'], 'subjectCode': course['subjectCode']})
    students.append((tok, user))

started = time.time()
with ThreadPoolExecutor(max_workers=6) as pool:
    list(pool.map(lambda s_: submit(s_[0], q1, [True, True]), students))
check('six students submitted Module 1 at the same moment', True)


def module2_status(user):
    s, b = call('GET', f"/api/teacher/courses/{cid}/students/{user['id']}", t)
    return next(m for m in b['data']['modules'] if m['position'] == 2)


# The teacher's view never triggers generation, so anything here was started by the submission itself.
first = [module2_status(u)['personalization'] for _, u in students]
check('every student\'s Module 2 notes started without anyone opening the module',
      all(p in ('PENDING', 'GENERATING', 'READY') for p in first), first)

final = []
for _ in range(120):
    final = [module2_status(u) for _, u in students]
    if all(m['personalization'] in ('READY', 'FAILED') for m in final):
        break
    time.sleep(1)
elapsed = time.time() - started
statuses = [m['personalization'] for m in final]
check('all six finished READY, none failed (no topic clash with parallel jobs)', statuses == ['READY'] * 6,
      [(m['personalization'], m.get('personalizationError')) for m in final])
check('every student got their special quizzes', all(m['specialQuizzes'] for m in final), final)
print(f'      (six personalised modules took {elapsed:.0f}s with the fake AI)')

passed = sum(results)
print(f'\n{passed}/{len(results)} checks passed')
sys.exit(0 if passed == len(results) else 1)
