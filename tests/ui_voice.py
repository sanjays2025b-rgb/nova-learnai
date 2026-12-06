#!/usr/bin/env python3
"""Browser walkthrough of the NOVA voice assistants in both portals. Headless Chrome has no microphone or voices, so
the page gets a stand-in for the browser's speech features: a fake microphone that 'hears' the phrases a test puts in
window.__heard, and a fake speaker that records what would be said in window.__spoken.
Needs the backend (TEST database, fake AI) and the frontend dev server running (see tests/README.md)."""
import sys

from playwright.sync_api import expect, sync_playwright

from config import WEB, launch, shots_dir
from helpers import seed_marks_class

SHOTS = shots_dir('voice')
issues, steps = [], []

FAKE_SPEECH = """
window.__heard = []; window.__spoken = []; window.__mics = 0;
class FakeRecognition {
  start() {
    window.__mics += 1;
    const phrase = window.__heard.shift();
    setTimeout(() => {
      if (window.__micError) { this.onerror && this.onerror({ error: window.__micError }); this.onend && this.onend(); return; }
      if (phrase === undefined) { this.onerror && this.onerror({ error: 'no-speech' }); this.onend && this.onend(); return; }
      const half = { 0: { transcript: phrase.slice(0, 4) }, isFinal: false, length: 1 };
      this.onresult && this.onresult({ results: [half], resultIndex: 0 });
      setTimeout(() => {
        this.onresult && this.onresult({ results: [{ 0: { transcript: phrase }, isFinal: true, length: 1 }], resultIndex: 0 });
        this.onend && this.onend();
      }, 250);
    }, 350);
  }
  stop() {}
  abort() {}
}
window.SpeechRecognition = FakeRecognition;
window.webkitSpeechRecognition = FakeRecognition;
Object.defineProperty(window, 'speechSynthesis', { configurable: true, value: {
  speaking: false, pending: false, paused: false,
  speak(u) { window.__spoken.push(u.text); setTimeout(() => u.onend && u.onend(new Event('end')), 40); },
  cancel() {}, pause() {}, resume() {}, getVoices() { return []; }, addEventListener() {}, removeEventListener() {},
} });
"""
NO_SPEECH = """
delete window.SpeechRecognition; delete window.webkitSpeechRecognition;
Object.defineProperty(window, 'SpeechRecognition', { value: undefined });
Object.defineProperty(window, 'webkitSpeechRecognition', { value: undefined });
"""


def ok(name):
    steps.append(name)
    print('OK  ', name)


c = seed_marks_class()
cid = c['course_id']
ann = c['students']['Ann'][1]
teacher = c['teacher']

with sync_playwright() as p:
    b = launch(p)

    def page(script=FAKE_SPEECH):
        ctx = b.new_context(viewport={'width': 1440, 'height': 900})
        ctx.add_init_script(script)
        pg = ctx.new_page()
        pg.on('console', lambda m: issues.append(f'console.{m.type}: {m.text}') if m.type in ('error', 'warning') else None)
        pg.on('pageerror', lambda e: issues.append(f'pageerror: {e}'))
        pg.set_default_timeout(30000)
        return pg

    def login(pg, portal, username):
        pg.goto(WEB + f'#/{portal}/login')
        pg.get_by_label('Username').fill(username)
        pg.get_by_label('Password').fill('secret123')
        pg.click('button[type=submit]')

    def spoken(pg):
        return pg.evaluate('window.__spoken.join(" ")')

    def wait_talk_ends(pg):
        expect(pg.locator('.assistant-drawer .voice-status')).to_have_count(0, timeout=60000)
        expect(pg.locator('.assistant-drawer .mic-button')).to_have_attribute('aria-pressed', 'false')

    # =========================================================== student
    pg = page()
    login(pg, 'student', ann['username'])
    pg.wait_for_selector('text=Maths: Functions')
    pg.goto(WEB + f'#/courses/{cid}/modules/1')
    pg.click('.assistant-fab')
    pg.wait_for_selector('.assistant-drawer-open >> text=Hi! I’m your study assistant.')
    expect(pg.locator('.assistant-drawer .mic-button')).to_be_visible()
    ok('the student chat has a Talk button and a read-aloud switch')

    pg.evaluate("window.__heard = ['What is a function?', 'quiz me', 'B', 'open my weak topics', 'stop']")
    pg.click('.assistant-drawer .mic-button')
    expect(pg.locator('.assistant-drawer .voice-status-listening')).to_be_visible()
    pg.wait_for_selector('.assistant-drawer .msg-user >> text=What is a function?')
    pg.wait_for_selector('.assistant-drawer .msg-assistant >> text=chlorophyll does?', timeout=60000)
    reply = pg.locator('.assistant-drawer .msg-assistant').last.inner_text()
    assert 'voice' in reply.split('Flags: ')[-1], reply
    pg.screenshot(path=f'{SHOTS}/01-student-talking.png')
    ok('a spoken question is sent in voice mode and answered')

    pg.wait_for_selector('.assistant-drawer .practice', timeout=60000)
    expect(pg.locator('.assistant-drawer .practice-option-right')).to_have_count(1, timeout=60000)
    pg.wait_for_function("location.hash.endsWith('/weak-topics')", timeout=60000)
    wait_talk_ends(pg)
    said = spoken(pg)
    assert 'You said: What is a function?' in said and '**' not in said and 'hidden reasoning' not in said, said
    assert 'Practice question.' in said and 'Say A, B, C or D.' in said, said
    assert ('Correct, well done!' in said) or ('Not quite. The answer is' in said), said
    assert 'Opening your weak topics.' in said, said
    answered = pg.locator('.assistant-drawer .practice-option').nth(1).get_attribute('aria-pressed')
    assert answered == 'true', answered
    ok('"quiz me", answering "B", "open my weak topics" and "stop" all work by voice, and every reply is read aloud')

    # Read aloud for typed messages
    pg.evaluate('window.__spoken = []')
    pg.click('.assistant-drawer button[aria-label="Read replies aloud"]')
    expect(pg.locator('.assistant-drawer button[aria-label="Stop reading replies aloud"]')).to_be_visible()
    pg.fill('.assistant-drawer textarea', 'Typed question')
    pg.keyboard.press('Enter')
    pg.wait_for_selector('.assistant-drawer .msg-assistant >> text=You said: Typed question', timeout=60000)
    pg.wait_for_function("window.__spoken.join(' ').includes('chlorophyll does?')", timeout=30000)
    reply = pg.locator('.assistant-drawer .msg-assistant').last.inner_text()
    assert 'voice' not in reply.split('Flags: ')[-1], reply
    pg.click('.assistant-drawer button[aria-label="Stop reading replies aloud"]')
    ok('"read replies aloud" speaks typed answers too, without switching the AI to voice mode')

    # Microphone blocked
    pg.evaluate("window.__micError = 'not-allowed'")
    pg.click('.assistant-drawer .mic-button')
    expect(pg.locator('.assistant-drawer .voice-status-error')).to_contain_text('microphone is blocked')
    pg.screenshot(path=f'{SHOTS}/02-mic-blocked.png')
    pg.click('.assistant-drawer .voice-status-error button')
    ok('a blocked microphone is explained instead of failing silently')
    pg.context.close()

    # =========================================================== browsers without speech input (e.g. Firefox)
    pg = page(NO_SPEECH)
    login(pg, 'student', ann['username'])
    pg.wait_for_selector('text=Maths: Functions')
    pg.goto(WEB + f'#/courses/{cid}/modules/1')
    pg.click('.assistant-fab')
    pg.wait_for_selector('.assistant-drawer-open .msg-user')  # Ann's earlier chat is loaded from the server
    expect(pg.locator('.assistant-drawer .mic-button')).to_have_count(0)
    expect(pg.locator('.assistant-drawer textarea')).to_be_enabled()
    ok('without speech input the Talk button is hidden and typing still works')
    pg.context.close()

    # =========================================================== teacher
    pg = page()
    login(pg, 'teacher', teacher['username'])
    pg.wait_for_selector('text=Maths: Functions')
    pg.click('.assistant-fab')
    pg.wait_for_selector('.assistant-drawer-open >> text=Hi! I’m NOVA, your teaching assistant.')
    pg.screenshot(path=f'{SHOTS}/03-teacher-welcome.png')
    pg.click('.assistant-drawer .suggestion:has-text("Which students need help the most?")')
    pg.wait_for_selector('.assistant-drawer .msg-assistant >> text=lowest=Cal Das 25%', timeout=60000)
    ok('the teacher portal has NOVA too, answering from the class marks')

    pg.evaluate("window.__spoken = []; window.__heard = ['Who should I help first?', 'open marks', 'stop']")
    pg.click('.assistant-drawer .mic-button')
    pg.wait_for_selector('.assistant-drawer .msg-user >> text=Who should I help first?')
    pg.wait_for_function("location.hash === '#/teacher/marks'", timeout=60000)
    wait_talk_ends(pg)
    reply = pg.locator('.assistant-drawer .msg-assistant').last.inner_text()
    assert 'voice' in reply.split('Flags: ')[-1] and 'I can see 2 earlier messages' in reply, reply
    said = spoken(pg)
    assert 'lowest=Cal Das 25%' in said and 'Opening marks.' in said, said
    pg.screenshot(path=f'{SHOTS}/04-teacher-marks-by-voice.png')
    ok('the teacher can ask out loud and say "open marks"; NOVA remembers the chat and speaks the answer')

    pg.reload()
    pg.click('.assistant-fab')
    expect(pg.locator('.assistant-drawer .msg-user')).to_have_count(2)
    ok('the teacher chat survives a page reload in the same tab')
    b.close()

print(f'\n{len(steps)} steps passed')
print('console/page issues:', len(issues))
for i in issues:
    print('  ', i)
unexpected = [i for i in issues if 'Failed to load resource' not in i]
if unexpected:
    print(f'FAIL: {len(unexpected)} unexpected console/page errors')
sys.exit(1 if unexpected else 0)
