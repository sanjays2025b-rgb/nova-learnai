#!/usr/bin/env python3
"""API test of Python coding questions: teacher authoring and validation, the student's quiz view, grading of code
answers, the review, marks, and the AI paths that read students' mistakes.
Needs a running backend on a TEST database, configured to use the fake AI (see tests/README.md)."""
import json
import sys
import time

import requests

from config import API, ai_calls
from helpers import ADD_TESTS, call, code_question, question, register, seed_code_class

results = []


def check(name, cond, detail=''):
    results.append(bool(cond))
    print(('PASS ' if cond else 'FAIL ') + name + ('' if cond else f'  -> {str(detail)[:600]}'))


c = seed_code_class()
t, st, cid, quiz = c['teacher_token'], c['student_token'], c['course_id'], c['quiz']

# ---- teacher side
s, b = call('GET', f'/api/teacher/quizzes/{quiz}', t)
qs = b['data']['questions']
check('teacher editor returns coding questions with starter code and tests',
      [q['kind'] for q in qs] == ['CHOICE', 'CODE', 'CODE'] and qs[1]['starterCode'].startswith('def add')
      and [x['label'] for x in qs[1]['tests']] == [l for l, _ in ADD_TESTS] and qs[1]['options'] == [], qs)

draft = call('POST', f"/api/teacher/modules/{c['m1']}/quizzes", t, json={'title': 'Draft'})[1]['data']['id']
s, b = call('PUT', f'/api/teacher/quizzes/{draft}', t, json={'title': 'Draft', 'questions': [
    code_question('Functions', 'No tests here', 'def f():\n    pass', [])]})
check('a coding question without tests is refused', s == 400 and 'at least one test' in b['error']['message'], (s, b))
s, b = call('PUT', f'/api/teacher/quizzes/{draft}', t, json={'title': 'Draft', 'questions': [
    {'topic': 'T', 'prompt': 'Q', 'options': ['only one'], 'correctIndex': 0, 'difficulty': 'EASY'}]})
check('a multiple-choice question still needs 2+ options', s == 400 and '2 to 6 options' in b['error']['message'], (s, b))
s, b = call('PUT', f'/api/teacher/quizzes/{draft}', t, json={'title': 'Draft', 'questions': [
    code_question('Functions', 'Indented', 'def f():\r\n    return 1\r\n\r\n', [('works', 'assert f() == 1')])]})
check('starter code keeps its indentation (Windows line ends tidied)',
      s == 200 and b['data']['questions'][0]['starterCode'] == 'def f():\n    return 1', b)

# ---- student view
s, b = call('GET', f'/api/student/quizzes/{quiz}', st)
view = b['data']['questions']
mcq, add, greet = view
check("student's quiz view has code questions with starter code and tests but no options",
      add['kind'] == 'CODE' and add['options'] == [] and len(add['tests']) == 3 and add['starterCode'].startswith('def add')
      and mcq['kind'] == 'CHOICE' and mcq['starterCode'] is None and mcq['tests'] is None, view)

right = next(o['id'] for o in mcq['options'] if o['label'] == 'Right')


def submit(answers):
    return call('POST', f'/api/student/quizzes/{quiz}/submissions', st, json={'answers': answers})


good_add = 'def add(a, b):\n    return a + b'
half_greet = 'def greet(name):\n    return f"Hello, {name}!"'
base = [{'questionId': mcq['id'], 'optionId': right}]
s, b = submit(base + [{'questionId': add['id'], 'code': good_add, 'testsPassed': 3, 'testsTotal': 2},
                      {'questionId': greet['id'], 'code': half_greet, 'testsPassed': 1, 'testsTotal': 2}])
check('test counts that do not match the question are refused', s == 400 and 'Run the tests' in b['error']['message'], (s, b))
s, b = submit(base + [{'questionId': add['id'], 'optionId': right},
                      {'questionId': greet['id'], 'code': half_greet, 'testsPassed': 1, 'testsTotal': 2}])
check('an option sent for a coding question is refused', s == 400 and 'Python code' in b['error']['message'], (s, b))
s, b = submit(base + [{'questionId': add['id']}, {'questionId': greet['id'], 'code': half_greet, 'testsPassed': 1, 'testsTotal': 2}])
check('an answer with neither option nor code fails validation', s == 400 and b['error']['code'] == 'VALIDATION_FAILED', (s, b))
s, b = submit(base + [{'questionId': add['id'], 'code': 'x' * 20001, 'testsPassed': 3, 'testsTotal': 3},
                      {'questionId': greet['id'], 'code': half_greet, 'testsPassed': 1, 'testsTotal': 2}])
check('code over 20000 characters is refused', s == 400, (s, b))

s, b = submit(base + [{'questionId': add['id'], 'code': good_add, 'testsPassed': 3, 'testsTotal': 3},
                      {'questionId': greet['id'], 'code': half_greet, 'testsPassed': 1, 'testsTotal': 2}])
r = b.get('data', {})
check('submitted: MCQ right, add 3/3 right, greet 1/2 wrong -> 2/3 = 66.67%, placed AVERAGE',
      s == 201 and r['correctCount'] == 2 and r['totalCount'] == 3 and float(r['scorePercent']) == 66.67
      and r['classification']['currentTier'] == 'AVERAGE', (s, b))
rev = {x['questionId']: x for x in r.get('review', [])}
check('review shows the code, test counts and tests for coding questions',
      rev[add['id']]['code'] == good_add and rev[add['id']]['correct'] and rev[greet['id']]['testsPassed'] == 1
      and rev[greet['id']]['testsTotal'] == 2 and not rev[greet['id']]['correct'] and len(rev[greet['id']]['tests']) == 2
      and rev[add['id']]['selectedOptionId'] is None and rev[mcq['id']]['kind'] == 'CHOICE', r.get('review'))
s, b = call('GET', f"/api/student/attempts/{r['attemptId']}", st)
check('the saved attempt shows the same code review later', s == 200 and
      next(x for x in b['data']['review'] if x['questionId'] == greet['id'])['code'] == half_greet, b)

# ---- everything that reads mistakes copes with code answers
for path in ['analytics', 'weak-topics', 'recommendations']:
    s, b = call('GET', f'/api/student/courses/{cid}/{path}', st)
    check(f'{path} works with a wrong coding answer', s == 200, (s, b))
s, b = call('GET', f'/api/student/courses/{cid}/analytics', st)
topics = {x.get('topicName'): x for x in b['data'].get('topics', [])}
check('coding answers count in topic analytics (Strings 0/1, Functions 2/2)',
      topics.get('Strings', {}).get('total') == 1 and topics.get('Strings', {}).get('correct') == 0
      and topics.get('Functions', {}).get('total') == 2, b['data'].get('topics'))
body = {'courseId': cid, 'conversationId': None, 'message': 'Explain my mistakes in this quiz', 'tutorMode': False,
        'context': {'quizId': quiz}}
r2 = requests.post(API + '/api/student/assistant/chat', headers={'Authorization': 'Bearer ' + st}, json=body, stream=True, timeout=60)
events = [line for line in r2.iter_lines(decode_unicode=True) if line.startswith('event:')]
check('the study assistant can discuss a quiz with code answers', r2.status_code == 200 and 'event:done' in events, events)
prompt = next((json.dumps(call_) for call_ in reversed(ai_calls()) if 'Explain my mistakes' in json.dumps(call_)), '')
check("the AI is told about the code answer in words ('passed 1 of 2 tests')", 'passed 1 of 2 tests' in prompt, prompt[-1500:])

# Module 2 is now unlocked; its personalised notes are written from the profile, which includes the code mistake.
s, b = call('GET', f'/api/student/courses/{cid}/modules/2', st)
status = None
for _ in range(40):
    s, b = call('GET', f'/api/student/courses/{cid}/modules/2', st)
    status = (b['data'].get('personalization') or {}).get('status')
    if status in ('READY', 'FAILED'):
        break
    time.sleep(1)
check('personalised Module 2 notes are written after a coding quiz', status == 'READY', b['data'].get('personalization'))

# ---- marks
s, b = call('GET', f'/api/teacher/courses/{cid}/gradebook', t)
row = b['data']['students'][0]
check('the gradebook counts coding answers like any other (66.67%)',
      s == 200 and float(row['grades'][str(quiz)]['percent']) == 66.67 and row['correctAnswers'] == 2, row)
qa = b['data']['quizzes'][0]
check('quiz analysis includes the coding answers (1 submission, 66.67% average)',
      qa['submissions'] == 1 and float(qa['averagePercent']) == 66.67, qa)

passed = sum(results)
print(f'\n{passed}/{len(results)} checks passed')
sys.exit(0 if passed == len(results) else 1)
