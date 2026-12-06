#!/usr/bin/env python3
"""Browser walkthrough of the two interface themes (HUD, the default, and Classic) across the main pages.
Needs the backend (TEST database, fake AI) and the frontend dev server running (see tests/README.md)."""
import sys

from playwright.sync_api import expect, sync_playwright

from config import WEB, launch, shots_dir
from helpers import seed_marks_class

SHOTS = shots_dir('theme')
issues, steps = [], []


def ok(name):
    steps.append(name)
    print('OK  ', name)


c = seed_marks_class()
teacher, cid, q1, q2 = c['teacher'], c['course_id'], c['q1'], c['q2']
ann = c['students']['Ann'][1]

with sync_playwright() as p:
    b = launch(p)
    ctx = b.new_context(viewport={'width': 1440, 'height': 900})
    pg = ctx.new_page()
    pg.on('console', lambda m: issues.append(f'console.{m.type}: {m.text}') if m.type in ('error', 'warning') else None)
    pg.on('pageerror', lambda e: issues.append(f'pageerror: {e}'))
    pg.set_default_timeout(20000)

    def shot(name, full=False):
        pg.wait_for_timeout(600)  # let the entrance animation settle
        pg.screenshot(path=f'{SHOTS}/{name}.png', full_page=full)

    def theme():
        return pg.evaluate('document.documentElement.dataset.theme')

    def font(selector):
        return pg.eval_on_selector(selector, 'e => getComputedStyle(e).fontFamily')

    # ---- landing: HUD by default
    pg.goto(WEB)
    pg.wait_for_selector('.portal-card')
    assert theme() == 'hud', theme()
    expect(pg.locator('.hud-emblem')).to_be_visible()
    expect(pg.locator('.hud-status')).to_contain_text('Learning system online')
    assert 'Orbitron' in font('.landing-hero h1'), font('.landing-hero h1')
    pg.wait_for_function("document.fonts.check('700 20px Orbitron') && document.fonts.check('700 20px Rajdhani')")
    shot('01-landing-hud', True)
    ok('HUD is the default: landing has the emblem, status line and HUD fonts (loaded from the app, not the web)')

    pg.goto(WEB + '#/teacher/login')
    pg.wait_for_selector('.auth-form')
    shot('02-sign-in-hud')
    pg.get_by_label('Username').fill(teacher['username'])
    pg.get_by_label('Password').fill('secret123')
    pg.click('button[type=submit]')
    pg.wait_for_selector('text=Maths: Functions')
    shot('03-teacher-home-hud')
    pg.goto(WEB + f'#/teacher/marks?course={cid}')
    pg.wait_for_selector('.gradebook')
    shot('04-marks-hud', True)
    pg.goto(WEB + f'#/teacher/quizzes/{q1}')
    pg.wait_for_selector('text=Marks Q1')
    shot('05-quiz-editor-hud')
    ok('teacher pages render in HUD: home, marks, quiz editor')

    # ---- switch to Classic from the sidebar; it is remembered after a reload
    pg.click('.sidebar .theme-toggle')
    assert theme() == 'classic', theme()
    expect(pg.locator('.sidebar .theme-toggle')).to_contain_text('Classic')
    pg.reload()
    pg.wait_for_selector('text=Marks Q1')
    assert theme() == 'classic', theme()
    assert 'Orbitron' not in font('.page-header h1'), font('.page-header h1')
    pg.goto(WEB + f'#/teacher/marks?course={cid}')
    pg.wait_for_selector('.gradebook')
    shot('06-marks-classic')
    pg.click('.sidebar .theme-toggle')
    assert theme() == 'hud'
    ok('the sidebar switch changes to Classic and back, and the choice survives a reload')

    # ---- student pages in HUD
    pg.click('button[aria-label="Sign out"]')
    pg.goto(WEB + '#/student/login')
    pg.get_by_label('Username').fill(ann['username'])
    pg.get_by_label('Password').fill('secret123')
    pg.click('button[type=submit]')
    pg.wait_for_selector('text=Maths: Functions')
    pg.goto(WEB + f'#/courses/{cid}')
    pg.wait_for_selector('.stat-tile')
    shot('07-course-home-hud', True)
    pg.goto(WEB + f'#/courses/{cid}/modules/1')
    pg.wait_for_selector('text=A function maps inputs to outputs')
    shot('08-module-hud')
    pg.goto(WEB + f'#/courses/{cid}/analytics')
    pg.wait_for_selector('.stat-tile')
    shot('09-analytics-hud', True)
    pg.click('.assistant-fab')
    pg.wait_for_selector('.assistant-drawer-open .composer')
    shot('10-assistant-hud')
    pg.keyboard.press('Escape')
    ok('student pages render in HUD: course home, module, marks, study assistant')

    # ---- phone size
    pg.set_viewport_size({'width': 390, 'height': 844})
    pg.goto(WEB + f'#/courses/{cid}')
    pg.wait_for_selector('.stat-tile')
    shot('11-mobile-hud', True)
    signed_out = b.new_context(viewport={'width': 390, 'height': 844})
    pg3 = signed_out.new_page()
    pg3.goto(WEB)
    pg3.wait_for_selector('.portal-card')
    pg3.wait_for_timeout(600)
    pg3.screenshot(path=f'{SHOTS}/12-landing-mobile-hud.png', full_page=True)
    ok('HUD works on a phone-sized screen')

    # ---- reduced motion stops the decorative animation
    ctx2 = b.new_context(viewport={'width': 1280, 'height': 800}, reduced_motion='reduce')
    pg2 = ctx2.new_page()
    pg2.goto(WEB)
    pg2.wait_for_selector('.hud-ring-2')
    assert pg2.eval_on_selector('.hud-ring-2', 'e => getComputedStyle(e).animationName') == 'none'
    ok('no moving rings for people who ask their system for reduced motion')
    b.close()

print(f'\n{len(steps)} steps passed')
print('console/page issues:', len(issues))
for i in issues:
    print('  ', i)
unexpected = [i for i in issues if 'Failed to load resource' not in i]
if unexpected:
    print(f'FAIL: {len(unexpected)} unexpected console/page errors')
sys.exit(1 if unexpected else 0)
