#!/usr/bin/env python3
"""Browser walkthrough of the teacher's AI check page: choose models, run, watch progress, read the recommendation
and answers, download the report. The fake AI plays qwen3:4b (good) and qwen3:8b (weak).
Needs the backend (TEST database, fake AI) and the frontend dev server running (see tests/README.md)."""
import sys

from playwright.sync_api import expect, sync_playwright

from config import WEB, ai_models, launch, shots_dir
from helpers import register

SHOTS = shots_dir('ai_check')
issues, steps = [], []


def ok(name):
    steps.append(name)
    print('OK  ', name)


tok, teacher = register('Uma Prasad', 'TEACHER')
GOOD, WEAK, HOSTED = ai_models(tok)

with sync_playwright() as p:
    b = launch(p)
    ctx = b.new_context(viewport={'width': 1440, 'height': 900}, accept_downloads=True)
    pg = ctx.new_page()
    pg.on('console', lambda m: issues.append(f'console.{m.type}: {m.text}') if m.type in ('error', 'warning') else None)
    pg.on('pageerror', lambda e: issues.append(f'pageerror: {e}'))
    pg.set_default_timeout(20000)

    pg.goto(WEB + '#/teacher/login')
    pg.get_by_label('Username').fill(teacher['username'])
    pg.get_by_label('Password').fill('secret123')
    pg.click('button[type=submit]')
    pg.wait_for_selector('nav >> text=AI check')
    pg.click('nav >> text=AI check')
    pg.wait_for_selector('h1:has-text("AI check")')
    expect(pg.locator('.ai-choose li')).to_have_count(2)
    expect(pg.locator('.ai-setup')).to_contain_text('Connected')
    ok('AI check in the teacher menu shows the setup and the installed models')

    pg.click('button:has-text("Check 2 models")')
    pg.wait_for_selector('text=Checking…')
    pg.wait_for_selector('.ai-task-pass, .ai-task-fail', timeout=60000)
    pg.screenshot(path=f'{SHOTS}/01-running.png')
    ok('progress shows task by task while the check runs')

    pg.wait_for_selector(f'text=Recommended: {GOOD}', timeout=180000)
    best = pg.locator('.ai-model-best')
    expect(best).to_contain_text(GOOD)
    expect(best.locator('.ai-model-score strong')).to_have_text('5/5')
    weak = pg.locator('.ai-model', has_text=WEAK)
    expect(weak.locator('.ai-task-problems').first).to_be_visible()
    expect(pg.locator('.alert')).to_contain_text(f"$OllamaModel = '{GOOD}'" if HOSTED is False else f'OPENAI_MODELS={GOOD}')
    maths = weak.locator('.ai-tasks > li', has_text='another subject')
    maths.locator('summary').click()
    expect(maths.locator('.ai-sample')).to_be_visible()
    expect(maths.locator('.ai-task-problems')).to_contain_text('x^3/3')
    pg.screenshot(path=f'{SHOTS}/02-results.png', full_page=True)
    ok('results show scores, problems, answers to read, and how to switch to the recommended model')

    with pg.expect_download() as dl:
        pg.click('button:has-text("Download report")')
    text = open(dl.value.path(), encoding='utf-8').read()
    assert f'**Recommended:** {GOOD}' in text and 'FAIL' in text, text[:500]
    ok('the report downloads as a Markdown file')
    b.close()

print(f'\n{len(steps)} steps passed')
print('console/page issues:', len(issues))
for i in issues:
    print('  ', i)
unexpected = [i for i in issues if 'Failed to load resource' not in i]
if unexpected:
    print(f'FAIL: {len(unexpected)} unexpected console/page errors')
sys.exit(1 if unexpected else 0)
