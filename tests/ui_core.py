#!/usr/bin/env python3
"""Browser walkthrough of the teacher and student portals (Playwright).
Needs the backend (TEST database, fake AI) and the frontend dev server running (see tests/README.md)."""
import os, sys, re, time, uuid, requests
from config import API, TEACHER_CODE, WEB, SAMPLES, launch, shots_dir
from playwright.sync_api import sync_playwright, expect

BASE = WEB
RUN = uuid.uuid4().hex[:5]
SHOTS = shots_dir('core')
issues = []
steps = []


def ok(name):
    steps.append(name)
    print('OK  ', name)


with sync_playwright() as p:
    b = launch(p)
    ctx = b.new_context(viewport={'width': 1440, 'height': 900}, accept_downloads=True)
    pg = ctx.new_page()
    pg.on('console', lambda m: issues.append(f'console.{m.type}: {m.text}') if m.type in ('error', 'warning') else None)
    pg.on('pageerror', lambda e: issues.append(f'pageerror: {e}'))
    pg.set_default_timeout(20000)

    def shot(name, full=True):
        pg.wait_for_timeout(400)
        pg.screenshot(path=f'{SHOTS}/{name}.png', full_page=full)

    def sign_out():
        pg.click('button[aria-label="Sign out"]')
        pg.wait_for_selector('text=Every student gets the course they need.')

    # ---------------------------------------------------------------- landing
    pg.goto(BASE)
    pg.wait_for_selector('text=Student portal')
    shot('01-landing')
    ok('landing shows both portals')

    # ---------------------------------------------------------------- teacher registers
    pg.click('.portal-teacher >> text=Create account')
    pg.wait_for_selector('text=Create a teacher account')
    t_email = f'meera.{RUN}'
    pg.get_by_label('Full name').fill('Meera Iyer')
    pg.get_by_label('Username').fill(t_email)
    pg.get_by_label('Password').fill('teach2026')
    if TEACHER_CODE:
        pg.get_by_label('Teacher sign-up code').fill(TEACHER_CODE)
    shot('02-teacher-register', False)
    pg.click('button[type=submit]')
    pg.wait_for_selector('text=Your teacher code')
    teacher_code = pg.locator('.teacher-code-hero code').inner_text()
    assert re.match(r'^T-[A-Z0-9]{6}$', teacher_code), teacher_code
    shot('03-teacher-home-empty')
    ok(f'teacher registered, code {teacher_code}')

    # ---------------------------------------------------------------- create course
    pg.get_by_label('Subject code').fill('bio101')
    pg.get_by_label('Course title').fill('Biology: Energy in Life')
    pg.get_by_label('Description (optional)').fill('How living things capture and release energy.')
    pg.click('button:has-text("Create course")')
    pg.wait_for_selector('text=Not published yet')
    expect(pg.locator('.checklist li')).to_have_count(2)
    shot('04-teacher-course-new')
    ok('course created with publish checklist')

    # ---------------------------------------------------------------- module 1 material
    pg.click('.module-card >> nth=0')
    pg.wait_for_selector('text=Base material')
    pg.click('button:has-text("Rename")')
    pg.get_by_label('Module title').fill('Photosynthesis')
    pg.click('form >> button:has-text("Save")')
    pg.wait_for_selector('h1:has-text("Photosynthesis")')
    pg.get_by_label('Title', exact=True).fill('Overview')
    pg.get_by_label('Content').fill('# Photosynthesis\n\nPlants convert **light energy** into chemical energy in the chloroplasts.\n\n- Chlorophyll absorbs red and blue light\n- Oxygen is released')
    pg.click('button:has-text("Add note")')
    pg.wait_for_selector('.material >> text=Overview')
    pg.click('button:has-text("Upload a file")')
    for f in ['photosynthesis.pdf', 'light-reactions.docx', 'calvin-cycle.pptx']:
        pg.set_input_files('input[type=file]', str(SAMPLES / f))
        pg.click('form >> button:has-text("Upload")')
        pg.wait_for_selector(f'.material >> text={f}')
    pg.set_input_files('input[type=file]', str(SAMPLES / 'old.doc'))
    pg.click('form >> button:has-text("Upload")')
    pg.wait_for_selector('text=Save the document as .docx')
    shot('05-teacher-module1-materials')
    ok('note + PDF/DOCX/PPTX uploaded; .doc rejected with hint')

    pg.click('.material:has-text("light-reactions.docx") >> button:has-text("View")')
    pg.wait_for_selector('.material-text:has-text("thylakoid")')
    with pg.expect_download() as dl:
        pg.click('.material:has-text("photosynthesis.pdf") >> button:has-text("Download")')
    assert dl.value.suggested_filename == 'photosynthesis.pdf', dl.value.suggested_filename
    ok('teacher views extracted text and downloads original')

    # ---------------------------------------------------------------- AI quiz draft
    pg.get_by_label('Number of questions').fill('5')
    pg.get_by_label('Instructions for the AI (optional)').fill('Mix easy and medium questions.')
    pg.click('button:has-text("Draft with AI")')
    pg.wait_for_selector('text=AI is drafting questions')
    shot('06-teacher-ai-drafting', False)
    pg.wait_for_selector('text=Draft — review', timeout=60000)
    pg.click('.quiz-row >> nth=0')
    pg.wait_for_selector('text=Review before publishing')
    shot('07-quiz-editor-ai-draft')
    first_prompt = pg.locator('.q-edit textarea >> nth=0')
    first_prompt.fill('Where in the cell does photosynthesis happen?')
    opts = pg.locator('.q-edit >> nth=0').locator('.q-option input.input')
    for i, label in enumerate(['Chloroplasts', 'Mitochondria', 'Nucleus', 'Ribosomes']):
        opts.nth(i).fill(label)
    pg.locator('.q-edit >> nth=0').locator('.q-option-radio input').nth(0).check()
    pg.click('button:has-text("Save changes")')
    pg.wait_for_selector('text=Saved.')
    pg.click('button:has-text("Publish to students")')
    pg.wait_for_selector('text=Published. Students can take it now.')
    shot('08-quiz-published', False)
    quiz_url = pg.url
    ok('AI draft reviewed, edited and published')

    # ---------------------------------------------------------------- module 2 + publish course
    pg.click('.back-link')
    pg.click('.back-link')
    pg.wait_for_selector('text=Not published yet')
    pg.click('.module-card >> nth=1')
    pg.wait_for_selector('text=Each student sees an AI-rewritten version')
    pg.get_by_label('Title', exact=True).fill('Respiration')
    pg.get_by_label('Content').fill('Cellular respiration releases energy from glucose in the mitochondria. Aerobic respiration needs oxygen and produces carbon dioxide and water.')
    pg.click('button:has-text("Add note")')
    pg.wait_for_selector('.material >> text=Respiration')
    pg.click('.back-link')
    pg.wait_for_selector('button:has-text("Publish course"):not([disabled])')
    pg.click('button:has-text("Publish course")')
    pg.wait_for_selector('text=Open to students')
    shot('09-course-published')
    ok('module 2 material added; course published')

    # token for API look-ups of correct answers (the teacher is the source of truth)
    t_token = requests.post(API + '/api/auth/login', json={'username': t_email, 'password': 'teach2026', 'role': 'TEACHER'}).json()['data']['token']
    TH = {'Authorization': 'Bearer ' + t_token}
    course_id = int(pg.url.rsplit('/', 1)[1])
    sign_out()

    # ---------------------------------------------------------------- student
    pg.click('.portal-student >> text=Create account')
    s_email = f'arjun.{RUN}'
    pg.get_by_label('Full name').fill('Arjun Kumar')
    pg.get_by_label('Username').fill(t_email)  # duplicate email across portals
    pg.get_by_label('Password').fill('learn2026')
    pg.click('button[type=submit]')
    pg.wait_for_selector('text=is already taken')
    shot('10-student-register-duplicate', False)
    pg.get_by_label('Username').fill(s_email)
    pg.click('button[type=submit]')
    pg.wait_for_selector('text=Join a course')
    shot('11-student-empty')
    ok('duplicate username blocked; student registered')

    pg.get_by_label('Teacher code').fill('T-ZZZZZZ')
    pg.click('button:has-text("Find courses")')
    pg.wait_for_selector('text=No teacher has the code T-ZZZZZZ')
    shot('12-join-unknown-teacher', False)
    pg.get_by_label('Teacher code').fill(teacher_code)
    pg.wait_for_selector('.course-option >> text=Biology: Energy in Life')
    expect(pg.locator('.course-option')).to_have_count(1)
    shot('12b-join-picker', False)
    pg.click('button:has-text("Join BIO101")')
    pg.wait_for_selector('text=Module 1 quizzes complete')
    shot('13-student-course-home')
    ok('unknown teacher code rejected; picked course from list and joined')

    pg.click('nav >> text=Modules')
    pg.wait_for_selector('text=Unlocks when you finish every Module 1 quiz.')
    shot('14-student-modules')
    pg.click('.module-card >> nth=0')
    pg.wait_for_selector('text=Module 1 places you')
    shot('15-student-module1')
    ok('module 1 open with material; later modules locked')

    # take the quiz: 3 of 5 right -> 60% AVERAGE
    quiz_id = int(quiz_url.rsplit('/', 1)[1])
    tq = requests.get(f'{API}/api/teacher/quizzes/{quiz_id}', headers=TH).json()['data']
    right = {q['prompt']: q['options'][q['correctIndex']] for q in tq['questions']}
    pg.click('text=Start quiz')
    pg.wait_for_selector('.question-card')
    for i in range(len(right)):
        prompt = pg.locator('.question-prompt').inner_text().strip()
        answer = right[prompt]
        labels = pg.locator('.option-label').all_inner_texts()
        choice = answer if i < 3 else next(l for l in labels if l != answer)
        pg.locator('.option', has_text=choice).first.click()
        if i == 0:
            shot('16-quiz-question', False)
        pg.click('button:has-text("Next")' if i < len(right) - 1 else 'button:has-text("Review answers")')
    pg.click('button:has-text("Submit quiz")')
    pg.wait_for_selector('text=You have been placed')
    shot('17-quiz-result-placed')
    ok('quiz submitted; placed AVERAGE at 60%')

    # ---------------------------------------------------------------- personalised module 2
    pg.goto(f'{BASE}#/courses/{course_id}/modules/2')
    pg.wait_for_selector('text=Writing your notes for the Average level')
    shot('18-module2-generating', False)
    pg.wait_for_selector('text=Personalised for you', timeout=90000)
    pg.wait_for_selector('.quiz-item >> text=Practice quiz')
    shot('19-module2-personalised')
    ok('module 2 notes + special practice quiz generated for AVERAGE')

    pg.click('nav >> text=My marks')
    pg.wait_for_selector('text=Your performance')
    shot('20-student-marks')
    pg.click('nav >> text=Course home')
    pg.wait_for_selector('text=Recommended next steps')
    shot('21-student-course-home-placed')
    ok('marks and course home render')

    # mobile
    pg.set_viewport_size({'width': 390, 'height': 844})
    pg.goto(f'{BASE}#/courses/{course_id}/modules/2')
    pg.wait_for_selector('text=Personalised for you')
    shot('22-mobile-module2')
    pg.set_viewport_size({'width': 1440, 'height': 900})

    # student cannot use the teacher portal
    pg.goto(f'{BASE}#/teacher/courses/{course_id}')
    pg.wait_for_selector('text=Hello, Arjun')
    ok('student sent back from teacher pages')
    sign_out()

    # wrong portal
    pg.goto(BASE + '#/teacher/login')
    pg.get_by_label('Username').fill(s_email)
    pg.get_by_label('Password').fill('learn2026')
    pg.click('button[type=submit]')
    pg.wait_for_selector('text=Go to the student portal')
    shot('23-wrong-portal', False)
    ok('student blocked at teacher sign-in with a link to the right portal')

    # ---------------------------------------------------------------- teacher sees marks
    pg.get_by_label('Username').fill(t_email)
    pg.get_by_label('Password').fill('teach2026')
    pg.click('button[type=submit]')
    pg.wait_for_selector('text=Your courses')
    shot('24-teacher-home')
    pg.click('.course-tile >> nth=0')
    pg.click('text=Students & marks')
    pg.wait_for_selector('.roster-table >> text=Arjun Kumar')
    shot('25-roster')
    pg.click('.roster-table >> text=Arjun Kumar')
    pg.wait_for_selector('text=Modules and personalisation')
    shot('26-student-detail')
    ok('teacher roster + student detail with personalised modules')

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
