"""Shared settings for the end-to-end test suites. Override with environment variables:

CAPI_API       backend URL                    (default http://localhost:8080)
CAPI_WEB       frontend URL                   (default http://localhost:5173)
CAPI_FAKE_AI   fake AI server from fake_ai.py (default http://127.0.0.1:11434)
CAPI_TEST_OUTPUT  folder for screenshots      (default tests/output)
CHROME_PATH    browser for Playwright         (default: Playwright's own Chromium)
"""
import os
import pathlib

import requests

HERE = pathlib.Path(__file__).resolve().parent
API = os.environ.get('CAPI_API', 'http://localhost:8080').rstrip('/')
WEB = os.environ.get('CAPI_WEB', 'http://localhost:5173').rstrip('/') + '/'
# The backend's TEACHER_SIGNUP_CODE, if it was started with one (the CI workflow and tests/README do).
TEACHER_CODE = os.environ.get('CAPI_TEACHER_CODE', '')
FAKE_AI = os.environ.get('CAPI_FAKE_AI', 'http://127.0.0.1:11434').rstrip('/')
SAMPLES = HERE / 'samples'
OUTPUT = pathlib.Path(os.environ.get('CAPI_TEST_OUTPUT', HERE / 'output'))


def shots_dir(name):
    path = OUTPUT / name
    path.mkdir(parents=True, exist_ok=True)
    return str(path)


def launch(playwright):
    chrome = os.environ.get('CHROME_PATH')
    if chrome:
        return playwright.chromium.launch(executable_path=chrome, args=['--no-sandbox'])
    return playwright.chromium.launch()


def ai_calls():
    """Every request the fake AI has received, oldest first."""
    return requests.get(FAKE_AI + '/calls', timeout=10).json()


def ai_models(token):
    """The fake AI's good and weak model, and whether the backend uses the hosted (OpenAI-style) connection."""
    import requests
    names = [m['name'] for m in requests.get(API + '/api/teacher/ai-check', headers={'Authorization': 'Bearer ' + token},
                                              timeout=30).json()['data']['models']]
    if 'qwen3:4b' in names:
        return 'qwen3:4b', 'qwen3:8b', False
    return 'qwen/qwen3.8-27b', 'openai/gpt-oss-120b', True
