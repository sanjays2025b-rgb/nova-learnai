#!/usr/bin/env python3
"""Browser walkthrough of Python coding exercises with real Python (Pyodide) running in the browser: the teacher
checks tests with a solution; a student writes code, runs tests, hits the time limit, submits and reviews.
Needs the backend (TEST database, fake AI) and the frontend dev server running (see tests/README.md)."""
import sys

from playwright.sync_api import expect, sync_playwright

from config import WEB, launch, shots_dir
from helpers import seed_code_class

SHOTS = shots_dir('code')
issues, steps = [], []
PY_WAIT = 90000  # first load of Python in a fresh browser


def ok(name):
    steps.append(name)
    print('OK  ', name)


c = seed_code_class()
teacher, student, quiz, cid = c['teacher'], c['student'], c['quiz'], c['course_id']

with sync_playwright() as p:
    b = launch(p)
    ctx = b.new_context(viewport={'width': 1366, 'height': 900})
    pg = ctx.new_page()
    pg.on('console', lambda m: issues.append(f'console.{m.type}: {m.text}') if m.type in ('error', 'warning') else None)
    pg.on('pageerror', lambda e: issues.append(f'pageerror: {e}'))
    pg.set_default_timeout(20000)

    def shot(name, full=False):
        pg.wait_for_timeout(300)
        pg.screenshot(path=f'{SHOTS}/{name}.png', full_page=full)

    def sign_in(portal, username):
        pg.goto(WEB + f'#/{portal}/login')
        pg.get_by_label('Username').fill(username)
        pg.get_by_label('Password').fill('secret123')
        pg.click('button[type=submit]')
        pg.wait_for_selector('text=Python: First Steps')

    # ---- teacher: coding questions in the editor; try the tests with a solution
    sign_in('teacher', teacher['username'])
    pg.goto(WEB + f'#/teacher/quizzes/{quiz}')
    pg.wait_for_selector('text=Python coding')
    expect(pg.locator('.q-edit .badge:has-text("Python coding")')).to_have_count(2)
    add_q = pg.locator('.q-edit').nth(1)
    add_q.locator('summary:has-text("Try the tests")').click()
    add_q.get_by_label('Solution to try for question 2').fill('def add(a, b):\n    return a + b')
    add_q.locator('button:has-text("Run the tests")').click()
    expect(add_q.locator('.code-score')).to_have_text('3 of 3 passed', timeout=PY_WAIT)
    add_q.get_by_label('Solution to try for question 2').fill('def add(a, b):\n    return a - b')
    add_q.locator('button:has-text("Run the tests")').click()
    expect(add_q.locator('.code-score')).to_have_text('1 of 3 passed')
    shot('01-teacher-editor', True)
    ok('teacher sees coding questions and checks the tests with a solution, in real Python')

    pg.click('button[aria-label="Sign out"]')

    # ---- student: the coding question
    sign_in('student', student['username'])
    pg.goto(WEB + f'#/quizzes/{quiz}')
    pg.wait_for_selector('.question-card')
    pg.locator('.option', has_text='Right').click()
    pg.click('button:has-text("Next")')
    editor = pg.get_by_label('Python code')
    expect(editor).to_have_value('def add(a, b):\n    pass')
    expect(pg.locator('.code-test')).to_have_count(3)

    # Enter after a line ending in ":" indents by four spaces; Tab indents too.
    editor.fill('')
    editor.press_sequentially('def add(a, b):')
    editor.press('Enter')
    editor.press_sequentially('return a + b')
    expect(editor).to_have_value('def add(a, b):\n    return a + b')
    ok('the editor auto-indents after ":"')

    editor.fill('def add(a, b):\n    return a +')
    pg.click('button:has-text("Run tests")')
    expect(pg.locator('.code-error')).to_contain_text('SyntaxError (line 2)', timeout=PY_WAIT)
    expect(pg.locator('.code-score')).to_have_text('0 of 3 tests passed')
    ok('a syntax error is shown with its line, and no test passes')

    editor.fill('def add(a, b):\n    print("adding")\n    return a + b')
    pg.click('button:has-text("Run tests")')
    expect(pg.locator('.code-score')).to_have_text('2 of 3 tests passed')
    expect(pg.locator('.code-output')).to_contain_text('adding')
    expect(pg.locator('.code-test-fail')).to_contain_text('prints nothing')
    shot('02-student-partial')
    ok('printed output is shown, and the output() test catches the extra print')

    editor.fill('def add(a, b):\n    while True:\n        pass')
    pg.click('button:has-text("Run tests")')
    expect(pg.locator('.code-error')).to_contain_text('Stopped after 5 seconds', timeout=15000)
    ok('an endless loop is stopped after 5 seconds and the page stays responsive')

    editor.fill('def add(a, b):\n    return a + b')
    pg.click('button:has-text("Run tests")')
    expect(pg.locator('.code-score')).to_have_text('3 of 3 tests passed', timeout=PY_WAIT)
    expect(pg.locator('.code-test-pass')).to_have_count(3)
    shot('03-student-all-pass')
    ok('after the time limit Python restarts and the fixed code passes all 3 tests')

    # ---- greet: run once, then change the code without re-running (submit must re-check it)
    pg.click('button:has-text("Next")')
    editor = pg.get_by_label('Python code')
    editor.fill('def greet(name):\n    return "Hi"')
    pg.click('button:has-text("Run tests")')
    expect(pg.locator('.code-score')).to_have_text('0 of 2 tests passed')
    editor.fill('def greet(name):\n    return f"Hello, {name}!"')
    expect(pg.locator('text=You changed the code since the last run')).to_be_visible()
    pg.click('button:has-text("Review answers")')
    expect(pg.locator('.submit-summary')).to_contain_text('Code: 3 of 3 tests passed')
    expect(pg.locator('.submit-summary')).to_contain_text('re-checked on submit')
    shot('04-review')
    pg.click('button:has-text("Submit quiz")')
    pg.wait_for_selector('text=Answer review', timeout=60000)
    ok('submitting re-runs changed code, so the code graded is the code submitted')

    # MCQ right, add 3/3, greet 1/2 (the f-string returns but does not print) -> 2 of 3
    expect(pg.locator('.review-code .code-score').nth(0)).to_have_text('3 of 3 tests passed')
    expect(pg.locator('.review-code .code-score').nth(1)).to_have_text('1 of 2 tests passed')
    expect(pg.locator('.review-code-block').nth(1)).to_contain_text('return f"Hello, {name}!"')
    shot('05-result', True)
    ok('the result shows each code answer with its tests passed (2 of 3 questions correct)')

    # ---- HUD look on a phone
    pg.set_viewport_size({'width': 390, 'height': 844})
    pg.goto(WEB + f'#/attempts/{pg.url.split("/")[-1]}' if 'attempts' in pg.url else WEB + f'#/courses/{cid}')
    pg.wait_for_timeout(800)
    shot('06-mobile', True)
    b.close()

print(f'\n{len(steps)} steps passed')
print('console/page issues:', len(issues))
for i in issues:
    print('  ', i)
unexpected = [i for i in issues if 'Failed to load resource' not in i]
if unexpected:
    print(f'FAIL: {len(unexpected)} unexpected console/page errors')
sys.exit(1 if unexpected else 0)
