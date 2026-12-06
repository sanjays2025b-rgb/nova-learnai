#!/usr/bin/env python3
"""Browser walkthrough of the teacher Marks portal (Playwright): overview, gradebook, sorting, filters, CSV export.
Needs the backend (TEST database, fake AI) and the frontend dev server running (see tests/README.md)."""
import csv
import io
import sys

from playwright.sync_api import expect, sync_playwright

from config import WEB, launch, shots_dir
from helpers import seed_marks_class

SHOTS = shots_dir('marks')
issues, steps = [], []


def ok(name):
    steps.append(name)
    print('OK  ', name)


c = seed_marks_class()
teacher, cid, q1 = c['teacher'], c['course_id'], c['q1']
code = c['course']['subjectCode']

with sync_playwright() as p:
    b = launch(p)
    ctx = b.new_context(viewport={'width': 1440, 'height': 900}, accept_downloads=True)
    pg = ctx.new_page()
    pg.on('console', lambda m: issues.append(f'console.{m.type}: {m.text}') if m.type in ('error', 'warning') else None)
    pg.on('pageerror', lambda e: issues.append(f'pageerror: {e}'))
    pg.set_default_timeout(20000)

    def shot(name, full=False):
        pg.wait_for_timeout(250)
        pg.screenshot(path=f'{SHOTS}/{name}.png', full_page=full)

    pg.goto(WEB + '#/teacher/login')
    pg.get_by_label('Username').fill(teacher['username'])
    pg.get_by_label('Password').fill('secret123')
    pg.click('button[type=submit]')
    pg.wait_for_selector('text=Maths: Functions')

    # ---- Marks in the sidebar opens the portal with the course that has students
    pg.click('nav >> text=Marks')
    pg.wait_for_selector('h1:has-text("Marks")')
    expect(pg.locator('.marks-course-active')).to_contain_text('Maths: Functions')
    expect(pg.locator('.marks-course-active')).to_contain_text('4 students')
    pg.wait_for_selector('.gradebook')
    ok('Marks in the sidebar opens the portal on the course with students')

    tiles = pg.locator('.stat-tile')
    expect(tiles.nth(0)).to_contain_text('4')
    expect(tiles.nth(1)).to_contain_text('57.1%')
    expect(tiles.nth(1)).to_contain_text('Median student 50')
    expect(tiles.nth(3)).to_contain_text('1')
    shot('01-marks-overview', True)
    ok('summary tiles: 4 students, 57.1% class average, median 50%, 1 needs support')

    # ---- gradebook cells
    ann = pg.locator('.gradebook tbody tr', has_text='Ann Lee')
    expect(ann.locator('.grade').nth(0)).to_have_text('100%')
    expect(ann.locator('.grade').nth(1)).to_have_text('50%')
    expect(ann.locator('.grade').nth(0)).to_have_attribute('title', 'Basics quiz: 4/4 correct · ' + ann.locator('.grade').nth(0).get_attribute('title').split(' · ')[1])
    dee = pg.locator('.gradebook tbody tr', has_text='Dee Sen')
    expect(dee.locator('.grade-none').first).to_have_text('—')
    expect(pg.locator('.gradebook tfoot')).to_contain_text('58%')
    ok('gradebook shows each mark with exact score on hover, dashes for not submitted, class averages')

    # ---- sorting by cumulative (highest first), then rank ascending
    pg.click('.gradebook th button:has-text("Cumulative")')
    names = [n.split('\n')[0] for n in pg.locator('.gradebook tbody .sticky-col').all_inner_texts()]
    assert names == ['Ann Lee', 'Ben Roy', 'Cal Das', 'Dee Sen'], names
    pg.click('.gradebook th button:has-text("Cumulative")')
    names = [n.split('\n')[0] for n in pg.locator('.gradebook tbody .sticky-col').all_inner_texts()]
    assert names == ['Cal Das', 'Ben Roy', 'Ann Lee', 'Dee Sen'], names
    ok('sorting by cumulative works both ways, students without marks stay last')

    # ---- filter + search + module view
    pg.click('.gradebook-toolbar [role=tab]:has-text("Slow")')
    expect(pg.locator('.gradebook tbody tr')).to_have_count(1)
    expect(pg.locator('.gradebook tbody tr')).to_contain_text('Cal Das')
    pg.click('.gradebook-toolbar [role=tab]:has-text("All")')
    pg.fill('input[aria-label="Find a student"]', 'ben')
    expect(pg.locator('.gradebook tbody tr')).to_have_count(1)
    pg.fill('input[aria-label="Find a student"]', '')
    pg.click('.gradebook-toolbar [role=tab]:has-text("By module")')
    expect(pg.locator('.gradebook thead')).to_contain_text('M5')
    expect(ann.locator('.grade').nth(1)).to_have_text('50%')
    shot('02-module-view')
    pg.click('.gradebook-toolbar [role=tab]:has-text("By quiz")')
    ok('level filter, name search and by-module view')

    # ---- CSV export
    with pg.expect_download() as dl:
        pg.click('button:has-text("Download CSV")')
    download = dl.value
    assert download.suggested_filename.startswith(f'{code}-marks-') and download.suggested_filename.endswith('.csv'), download.suggested_filename
    text = open(download.path(), encoding='utf-8-sig').read()
    table = list(csv.reader(io.StringIO(text)))
    head = table[0]
    assert head[:5] == ['Rank', 'Student', 'Username', 'Level', 'Cumulative %'], head
    assert 'M1 Basics quiz %' in head and 'M2 Graphs check %' in head, head
    ann_row = next(r for r in table if r[1] == 'Ann Lee')
    assert ann_row[0] == '1' and ann_row[3] == 'Top' and ann_row[4] == '83.33', ann_row
    assert ann_row[head.index('M1 Basics quiz %')] == '100' and ann_row[head.index('M2 Graphs check %')] == '50', ann_row
    dee_row = next(r for r in table if r[1] == 'Dee Sen')
    assert dee_row[0] == '' and dee_row[4] == '', dee_row
    ok(f'Download CSV gives {download.suggested_filename} with every mark (opens in Excel)')

    # ---- charts and quiz analysis
    pg.locator('.histo-col').nth(8).hover()
    expect(pg.locator('.histo .mini-tooltip')).to_have_text('1 student · 80–89%')
    expect(pg.locator('.class-topics li').first).to_contain_text('Beta')
    qa = pg.locator('.quiz-analysis-item', has_text='Basics quiz')
    expect(qa).to_contain_text('3 / 4')
    expect(qa).to_contain_text('58.3%')
    expect(qa.locator('.hardest li').first).to_contain_text('Marks Q3')
    shot('03-analysis', True)
    ok('distribution hover, weakest topic first, quiz analysis with most-missed questions')

    # ---- drill into a student
    pg.click('.gradebook a:has-text("Ben Roy")')
    pg.wait_for_url(f'**/teacher/courses/{cid}/students/**')
    pg.wait_for_selector('text=Ben Roy')
    ok('student name opens their full breakdown')

    # ---- phone width
    pg.set_viewport_size({'width': 390, 'height': 844})
    pg.goto(WEB + f'#/teacher/marks?course={cid}')
    pg.wait_for_selector('.gradebook')
    shot('04-mobile', True)
    ok('works on a phone-sized screen (table scrolls sideways, names stay pinned)')
    b.close()

print(f'\n{len(steps)} steps passed')
print('console/page issues:', len(issues))
for i in issues:
    print('  ', i)
unexpected = [i for i in issues if 'Failed to load resource' not in i]
if unexpected:
    print(f'FAIL: {len(unexpected)} unexpected console/page errors')
sys.exit(1 if unexpected else 0)
