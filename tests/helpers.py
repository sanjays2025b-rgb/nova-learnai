"""Shared helpers for the test suites: API calls and a ready-made class with known marks."""
import uuid

import requests

from config import API, TEACHER_CODE

R = uuid.uuid4().hex[:5]


def H(token):
    return {'Authorization': 'Bearer ' + token}


def call(method, path, token=None, **kw):
    r = requests.request(method, API + path, headers=H(token) if token else {}, timeout=60, **kw)
    try:
        body = r.json()
    except ValueError:
        body = r.text
    return r.status_code, body


def register(name, role):
    body = {'fullName': name, 'username': f'{name.split()[0].lower()}{R}', 'password': 'secret123', 'role': role}
    if role == 'TEACHER' and TEACHER_CODE:
        body['teacherSignupCode'] = TEACHER_CODE
    s, b = call('POST', '/api/auth/register', json=body)
    assert s == 201, (s, b)
    return b['data']['token'], b['data']['user']


def question(topic, prompt):
    return {'topic': topic, 'prompt': prompt, 'options': ['Right', 'Wrong 1', 'Wrong 2', 'Wrong 3'], 'correctIndex': 0,
            'explanation': 'Because.', 'difficulty': 'EASY'}


def submit(token, quiz_id, right):
    """Answer the quiz, getting question i right when right[i] is True."""
    s, b = call('GET', f'/api/student/quizzes/{quiz_id}', token)
    assert s == 200, (s, b)
    answers = []
    for q, ok in zip(b['data']['questions'], right):
        pick = next(o for o in q['options'] if (o['label'] == 'Right') == ok)
        answers.append({'questionId': q['id'], 'optionId': pick['id']})
    s, b = call('POST', f'/api/student/quizzes/{quiz_id}/submissions', token, json={'answers': answers})
    assert s in (200, 201), (s, b)
    return b['data']


def seed_marks_class():
    """A course with a Module 1 quiz (topics Alpha, Beta), a Module 2 checkpoint (Gamma) and an unpublished draft.
    Ann gets 4/4 then 1/2, Ben 2/4, Cal 1/4; Dee has not submitted anything."""
    # ---- a course with a Module 1 quiz (topics Alpha, Beta) and a Module 2 checkpoint (topic Gamma)
    t, teacher = register('Maya Rao', 'TEACHER')
    s, b = call('POST', '/api/teacher/courses', t, json={'subjectCode': f'M{R[:4].upper()}', 'title': 'Maths: Functions'})
    course = b['data']
    cid = course['id']
    m1, m2 = course['modules'][0]['id'], course['modules'][1]['id']
    call('PUT', f'/api/teacher/modules/{m1}', t, json={'title': 'Basics', 'summary': 'Start here'})
    call('POST', f'/api/teacher/modules/{m1}/notes', t, json={'title': 'Notes', 'content': 'A function maps inputs to outputs.'})
    call('PUT', f'/api/teacher/modules/{m2}', t, json={'title': 'Graphs', 'summary': 'Plotting'})
    call('POST', f'/api/teacher/modules/{m2}/notes', t, json={'title': 'Notes', 'content': 'A graph shows a function.'})

    q1 = call('POST', f'/api/teacher/modules/{m1}/quizzes', t, json={'title': 'Basics quiz'})[1]['data']['id']
    call('PUT', f'/api/teacher/quizzes/{q1}', t, json={'title': 'Basics quiz', 'questions': [
        question('Alpha', 'Marks Q1'), question('Alpha', 'Marks Q2'), question('Beta', 'Marks Q3'), question('Beta', 'Marks Q4')]})
    call('POST', f'/api/teacher/quizzes/{q1}/publish', t)
    q2 = call('POST', f'/api/teacher/modules/{m2}/quizzes', t, json={'title': 'Graphs check'})[1]['data']['id']
    call('PUT', f'/api/teacher/quizzes/{q2}', t, json={'title': 'Graphs check', 'questions': [
        question('Gamma', 'Marks Q5'), question('Gamma', 'Marks Q6')]})
    call('POST', f'/api/teacher/quizzes/{q2}/publish', t)
    draft = call('POST', f'/api/teacher/modules/{m2}/quizzes', t, json={'title': 'Unpublished draft'})[1]['data']['id']
    s, b = call('POST', f'/api/teacher/courses/{cid}/publish', t)
    assert s == 200, (s, b)

    # ---- four students: Ann 4/4 then 1/2, Ben 2/4, Cal 1/4, Dee nothing
    students = {}
    for name in ['Ann Lee', 'Ben Roy', 'Cal Das', 'Dee Sen']:
        tok, user = register(name, 'STUDENT')
        s, b = call('POST', '/api/student/enrollments', tok, json={'teacherCode': teacher['teacherCode'], 'subjectCode': course['subjectCode']})
        assert s in (200, 201), (s, b)
        students[name.split()[0]] = (tok, user)
    submit(students['Ann'][0], q1, [True, True, True, True])
    submit(students['Ben'][0], q1, [True, True, False, False])
    submit(students['Cal'][0], q1, [True, False, False, False])
    submit(students['Ann'][0], q2, [True, False])

    return {'teacher_token': t, 'teacher': teacher, 'course': course, 'course_id': cid, 'q1': q1, 'q2': q2,
            'draft': draft, 'students': students}


def code_question(topic, prompt, starter, tests):
    return {'kind': 'CODE', 'topic': topic, 'prompt': prompt, 'explanation': 'Write a function that passes the tests.',
            'difficulty': 'EASY', 'starterCode': starter, 'tests': [{'label': l, 'code': c} for l, c in tests]}


ADD_TESTS = [('adds small numbers', 'assert add(2, 3) == 5'), ('adds negatives', 'assert add(-1, -4) == -5'),
             ('prints nothing', 'add(1, 2)\nassert output() == ""')]
GREET_TESTS = [('greets Ann', 'assert greet("Ann") == "Hello, Ann!"'), ('prints the greeting', 'greet("Bo")\nassert "Hello, Bo!" in output()')]


def seed_code_class():
    """A published course whose Module 1 quiz has one multiple-choice question and two Python coding questions
    (add: 3 tests, greet: 2 tests), plus one enrolled student who has not answered anything yet."""
    t, teacher = register('Ravi Nair', 'TEACHER')
    s, b = call('POST', '/api/teacher/courses', t, json={'subjectCode': f'PY{R[:4].upper()}', 'title': 'Python: First Steps'})
    assert s == 201, (s, b)
    course = b['data']
    cid, m1, m2 = course['id'], course['modules'][0]['id'], course['modules'][1]['id']
    call('PUT', f'/api/teacher/modules/{m1}', t, json={'title': 'Functions', 'summary': 'def and return'})
    call('POST', f'/api/teacher/modules/{m1}/notes', t, json={'title': 'Notes', 'content': 'A function is defined with def and gives back a value with return.'})
    call('PUT', f'/api/teacher/modules/{m2}', t, json={'title': 'Loops', 'summary': 'for and while'})
    call('POST', f'/api/teacher/modules/{m2}/notes', t, json={'title': 'Notes', 'content': 'A for loop repeats code for each item.'})
    quiz = call('POST', f'/api/teacher/modules/{m1}/quizzes', t, json={'title': 'Functions quiz'})[1]['data']['id']
    s, b = call('PUT', f'/api/teacher/quizzes/{quiz}', t, json={'title': 'Functions quiz', 'questions': [
        question('Functions', 'Which keyword defines a function?'),
        code_question('Functions', 'Write `add(a, b)` that returns the sum of a and b.', 'def add(a, b):\n    pass', ADD_TESTS),
        code_question('Strings', 'Write `greet(name)` that returns "Hello, <name>!" and also prints it.', 'def greet(name):\n    pass', GREET_TESTS),
    ]})
    assert s == 200, (s, b)
    call('POST', f'/api/teacher/quizzes/{quiz}/publish', t)
    s, b = call('POST', f'/api/teacher/courses/{cid}/publish', t)
    assert s == 200, (s, b)
    st, student = register('Isha Rao', 'STUDENT')
    s, b = call('POST', '/api/student/enrollments', st, json={'teacherCode': teacher['teacherCode'], 'subjectCode': course['subjectCode']})
    assert s in (200, 201), (s, b)
    return {'teacher_token': t, 'teacher': teacher, 'course': course, 'course_id': cid, 'quiz': quiz, 'm1': m1,
            'student_token': st, 'student': student}
