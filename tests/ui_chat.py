#!/usr/bin/env python3
"""Browser walkthrough of the interactive study assistant (Playwright).
Needs the backend (TEST database, fake AI) and the frontend dev server running (see tests/README.md)."""
import os, sys, uuid, requests
from config import API, TEACHER_CODE, WEB, launch, shots_dir
from playwright.sync_api import sync_playwright, expect

BASE = WEB
R = uuid.uuid4().hex[:5]
SHOTS = shots_dir('chat')
issues, steps = [], []


def ok(name):
    steps.append(name)
    print('OK  ', name)


def H(t):
    return {'Authorization': 'Bearer ' + t}


def reg(name, role):
    d = requests.post(API + '/api/auth/register', json={'fullName': name, 'username': f'{name.split()[0].lower()}{R}',
                                                        'password': 'secret123', 'role': role,
                                                        'teacherSignupCode': TEACHER_CODE or None}).json()['data']
    return d['token'], d['user']


# ---- setup through the API
t, teacher = reg('Meera Iyer', 'TEACHER')
c = requests.post(API + '/api/teacher/courses', headers=H(t), json={'subjectCode': 'BIO101', 'title': 'Biology: Energy in Life'}).json()['data']
cid, m1 = c['id'], c['modules'][0]['id']
requests.put(API + f'/api/teacher/modules/{m1}', headers=H(t), json={'title': 'Photosynthesis', 'summary': 'How plants capture light'})
requests.post(API + f'/api/teacher/modules/{m1}/notes', headers=H(t), json={'title': 'Overview', 'content': 'Chlorophyll in chloroplasts absorbs light energy. Plants release oxygen.'})
qid = requests.post(API + f'/api/teacher/modules/{m1}/quizzes', headers=H(t), json={'title': 'Light quiz'}).json()['data']['id']
qs = [{'topic': 'Light absorption', 'prompt': f'Which pigment absorbs light ({i})?', 'options': ['Chlorophyll', 'Keratin', 'Insulin', 'Melanin'],
       'correctIndex': 0, 'explanation': 'Chlorophyll absorbs light.', 'difficulty': 'EASY'} for i in range(4)]
requests.put(API + f'/api/teacher/quizzes/{qid}', headers=H(t), json={'title': 'Light quiz', 'questions': qs})
requests.post(API + f'/api/teacher/quizzes/{qid}/publish', headers=H(t))
requests.post(API + f'/api/teacher/courses/{cid}/publish', headers=H(t))
s, student = reg('Arjun Kumar', 'STUDENT')
requests.post(API + '/api/student/enrollments', headers=H(s), json={'teacherCode': teacher['teacherCode'], 'subjectCode': 'BIO101'})

with sync_playwright() as p:
    b = launch(p)
    ctx = b.new_context(viewport={'width': 1440, 'height': 900})
    pg = ctx.new_page()
    pg.on('console', lambda m: issues.append(f'console.{m.type}: {m.text}') if m.type in ('error', 'warning') else None)
    pg.on('pageerror', lambda e: issues.append(f'pageerror: {e}'))
    pg.set_default_timeout(20000)

    def idle(scope='.assistant-drawer'):
        expect(pg.locator(f'{scope} .caret')).to_have_count(0, timeout=30000)
        expect(pg.locator(f'{scope} button:has-text("Stop")')).to_have_count(0, timeout=30000)

    def shot(name, full=False):
        pg.wait_for_timeout(300)
        pg.screenshot(path=f'{SHOTS}/{name}.png', full_page=full)

    pg.goto(BASE + '#/student/login')
    pg.get_by_label('Username').fill(student['username'])
    pg.get_by_label('Password').fill('secret123')
    pg.click('button[type=submit]')
    pg.wait_for_selector('text=Biology: Energy in Life')

    # ---- floating bubble on the module page
    pg.goto(BASE + f'#/courses/{cid}/modules/1')
    pg.wait_for_selector('text=Module 1 places you')
    expect(pg.locator('.assistant-fab')).to_be_visible()
    shot('01-module-with-bubble')
    pg.click('.assistant-fab')
    pg.wait_for_selector('.assistant-drawer-open >> text=Hi! I’m your study assistant.')
    expect(pg.locator('.assistant-drawer .context-chip')).to_have_text('Module 1')
    shot('02-drawer-welcome')
    ok('bubble opens the chat drawer with Module 1 as context')

    # ---- live typing
    pg.click('.assistant-drawer .suggestion:has-text("Explain Module 1 simply")')
    pg.wait_for_selector('.assistant-drawer .caret')
    shot('03-streaming')
    pg.wait_for_selector('.assistant-drawer .msg-assistant >> text=chlorophyll does?', timeout=30000)
    expect(pg.locator('.assistant-drawer .caret')).to_have_count(0)
    txt = pg.locator('.assistant-drawer .msg-assistant').last.inner_text()
    assert 'hidden reasoning' not in txt and 'material' in txt, txt
    ok('reply streams in with a typing caret, grounded in the module material')

    # ---- memory + hints first
    idle()
    pg.click('.assistant-drawer .toggle')
    expect(pg.locator('.assistant-drawer .toggle')).to_have_attribute('aria-checked', 'true')
    pg.fill('.assistant-drawer textarea', 'Explain it simpler please')
    pg.keyboard.press('Enter')
    pg.wait_for_selector('.assistant-drawer .msg-assistant >> text=I can see 2 earlier messages', timeout=30000)
    assert 'tutor' in pg.locator('.assistant-drawer .msg-assistant').last.inner_text()
    ok('follow-up remembers the chat; Hints first reaches the AI')

    # ---- quiz me
    idle()
    pg.click('.assistant-drawer button[title="Ask me a practice question"]')
    pg.wait_for_selector('.assistant-drawer .practice-question', timeout=30000)
    shot('04-practice-question')
    options = pg.locator('.assistant-drawer .practice-option')
    expect(options).to_have_count(4)
    wrong = [i for i in range(4) if not options.nth(i).inner_text().split('\n')[-1].startswith('Right')][0]
    options.nth(wrong).click()
    pg.wait_for_selector('.assistant-drawer .practice-feedback-wrong')
    expect(pg.locator('.assistant-drawer .practice-option-right')).to_have_count(1)
    shot('05-practice-feedback')
    pg.click('.assistant-drawer button:has-text("Explain it to me")')
    pg.wait_for_selector('.assistant-drawer .msg-user >> text=Can you explain why', timeout=30000)
    pg.wait_for_selector('.assistant-drawer .msg-assistant >> nth=-1 >> text=chlorophyll does?', timeout=30000)
    idle()
    ok('Quiz me: question, instant right/wrong feedback, "Explain it to me" follow-up')

    # ---- stop
    pg.fill('.assistant-drawer textarea', 'Stop me now')
    pg.keyboard.press('Enter')
    pg.wait_for_selector('.assistant-drawer button:has-text("Stop")')
    pg.wait_for_timeout(1500)
    pg.click('.assistant-drawer button:has-text("Stop")')
    pg.wait_for_selector('.assistant-drawer .msg-assistant >> nth=-1 >> text=(stopped)')
    expect(pg.locator('.assistant-drawer button:has-text("Stop")')).to_have_count(0)
    ok('Stop ends the reply and keeps what was written')

    # ---- full page shares the conversation
    pg.click('.assistant-drawer a[title="Open full page"]')
    pg.wait_for_selector('h1:has-text("Ask NOVA")')
    pg.wait_for_selector('.chat-page .practice-question')
    expect(pg.locator('.assistant-fab')).to_have_count(0)
    shot('06-full-page', True)
    ok('full page shows the same conversation; bubble hidden there')
    pg.click('.chat-page button[aria-label="Start a new chat"]')
    pg.wait_for_selector('.chat-page >> text=Hi! I’m your study assistant.')
    ok('New chat starts empty')

    # ---- quiz page: hints only
    pg.goto(BASE + f'#/quizzes/{qid}')
    pg.wait_for_selector('.question-card')
    pg.click('.assistant-fab')
    pg.wait_for_selector('.assistant-drawer-open .context-chip:has-text("This quiz")')
    expect(pg.locator('.assistant-drawer-open')).to_contain_text('I’ll give hints, not answers')
    pg.fill('.assistant-drawer textarea', 'What is the answer to question 1?')
    pg.keyboard.press('Enter')
    pg.wait_for_selector('.assistant-drawer .msg-assistant >> nth=-1 >> text=quiz-lock', timeout=30000)
    shot('07-quiz-hints-only')
    ok('on a quiz the assistant is locked to hints')
    pg.keyboard.press('Escape')
    expect(pg.locator('.assistant-drawer-open')).to_have_count(0)

    # ---- links from other pages: submit the quiz badly, then use weak topics
    sv = requests.get(API + f'/api/student/quizzes/{qid}', headers=H(s)).json()['data']
    answers = [{'questionId': q['id'], 'optionId': next(o['id'] for o in q['options'] if o['label'] != 'Chlorophyll')} for q in sv['questions']]
    requests.post(API + f'/api/student/quizzes/{qid}/submissions', headers=H(s), json={'answers': answers})
    pg.goto(BASE + f'#/courses/{cid}/weak-topics')
    pg.wait_for_selector('text=Light absorption')
    pg.click('a:has-text("Practise")')
    pg.wait_for_selector('.chat-page .practice-question', timeout=30000)
    expect(pg.locator('.chat-page .context-chip')).to_have_text('Module 1')
    ok('"Practise" on a weak topic opens the chat with a practice question on it')
    pg.goto(BASE + f'#/courses/{cid}/weak-topics')
    pg.wait_for_selector('text=Light absorption')
    pg.click('a:has-text("Explain it")')
    pg.wait_for_selector('.chat-page .msg-user >> text=Explain "Light absorption"', timeout=30000)
    pg.wait_for_selector('.chat-page .msg-assistant >> nth=-1 >> text=chlorophyll does?', timeout=30000)
    idle('.chat-page')
    expect(pg.locator('.chat-page .msg-user >> text=Explain "Light absorption"')).to_have_count(1)
    pg.wait_for_selector('.chat-page .msg-assistant >> nth=-1 >> text=chlorophyll does?', timeout=30000)
    ok('"Explain it" on a weak topic asks the assistant automatically')

    # ---- the drawer shows what was said on the full page
    pg.goto(BASE + f'#/courses/{cid}/modules/1')
    pg.wait_for_selector('text=Module 1 places you')
    pg.click('.assistant-fab')
    pg.wait_for_selector('.assistant-drawer-open .msg-user >> text=Explain "Light absorption"')
    ok('the bubble shows the same, up-to-date conversation as the full page')
    pg.keyboard.press('Escape')

    # ---- mobile
    pg.set_viewport_size({'width': 390, 'height': 844})
    pg.goto(BASE + f'#/courses/{cid}/modules/1')
    pg.wait_for_selector('text=Module 1 places you')
    pg.click('.assistant-fab')
    pg.wait_for_selector('.assistant-drawer-open .composer')
    shot('08-mobile-drawer')
    ok('drawer works on a phone-sized screen')
    b.close()

print(f'\n{len(steps)} steps passed')
print('console/page issues:', len(issues))
for i in issues:
    print('  ', i)

# HTTP errors from the deliberate negative checks show up as "Failed to load resource"; anything else fails the run.
unexpected = [i for i in issues if 'Failed to load resource' not in i]
if unexpected:
    print(f'FAIL: {len(unexpected)} unexpected console/page errors')
sys.exit(1 if unexpected else 0)
