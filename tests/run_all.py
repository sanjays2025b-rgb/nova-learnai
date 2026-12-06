#!/usr/bin/env python3
"""Runs every end-to-end suite against a running N.O.V.A. LearnAI and prints one summary.

These suites create teachers, students and courses, so run them ONLY against a test database, never your
real one. To confirm that, set CAPI_E2E=1 (the GitHub workflow does this for its throw-away database).

The backend must use the fake AI (OLLAMA_BASE_URL pointing at it). If the fake AI is not running, this
script starts it on the port from CAPI_FAKE_AI and stops it at the end.

Usage:
  CAPI_E2E=1 python tests/run_all.py            all suites
  CAPI_E2E=1 python tests/run_all.py --api-only  skip the browser walkthroughs
  CAPI_E2E=1 python tests/run_all.py marks       only suites whose name contains "marks"
"""
import argparse
import os
import subprocess
import sys
import time
import urllib.parse

import requests

from config import API, FAKE_AI, HERE, OUTPUT, WEB

API_SUITES = ['api_core', 'api_chat', 'api_marks', 'api_code', 'api_ai_jobs', 'api_ai_check', 'api_public', 'api_teacher_assistant', 'api_hosted_ai']
UI_SUITES = ['ui_core', 'ui_chat', 'ui_marks', 'ui_theme', 'ui_code', 'ui_ai_check', 'ui_voice']


def reachable(url):
    try:
        return requests.get(url, timeout=5).status_code < 500
    except requests.RequestException:
        return False


def wait_for(url, seconds):
    deadline = time.time() + seconds
    while time.time() < deadline:
        if reachable(url):
            return True
        time.sleep(1)
    return False


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('--api-only', action='store_true', help='skip the browser walkthroughs')
    parser.add_argument('only', nargs='*', help='run only suites whose name contains one of these words')
    args = parser.parse_args()

    if os.environ.get('CAPI_E2E') != '1':
        print('These suites create accounts and courses. Run them only against a TEST database,\n'
              'then set CAPI_E2E=1 to confirm. See tests/README.md.')
        return 2

    suites = API_SUITES + ([] if args.api_only else UI_SUITES)
    if args.only:
        suites = [s for s in suites if any(word in s for word in args.only)]

    if not wait_for(API + '/api/health', 5):
        print(f'The backend is not reachable at {API}. Start it first (see tests/README.md).')
        return 2
    if any(s.startswith('ui_') for s in suites) and not wait_for(WEB, 5):
        print(f'The frontend is not reachable at {WEB}. Start it with "npm run dev" in frontend/.')
        return 2

    fake = None
    if not reachable(FAKE_AI + '/api/tags'):
        port = str(urllib.parse.urlparse(FAKE_AI).port or 11434)
        fake = subprocess.Popen([sys.executable, str(HERE / 'fake_ai.py'), port, '1'])
        if not wait_for(FAKE_AI + '/api/tags', 10):
            print('Could not start the fake AI.')
            fake.terminate()
            return 2
        print(f'Started the fake AI on port {port}.')

    logs = OUTPUT / 'logs'
    logs.mkdir(parents=True, exist_ok=True)
    results = []
    try:
        for suite in suites:
            started = time.time()
            print(f'\n=== {suite}', flush=True)
            proc = subprocess.run([sys.executable, str(HERE / f'{suite}.py')], cwd=HERE, capture_output=True, text=True,
                                  timeout=900)
            output = proc.stdout + proc.stderr
            (logs / f'{suite}.log').write_text(output, encoding='utf-8')
            lines = [line for line in output.splitlines() if line.strip()]
            summary = next((line for line in reversed(lines) if 'passed' in line), '')
            passed = proc.returncode == 0
            results.append((suite, passed, time.time() - started, summary))
            if passed:
                print(f'PASS  {summary}  ({time.time() - started:.0f}s)')
            else:
                print('\n'.join(lines[-25:]))
                print(f'FAIL  exit code {proc.returncode}; full log in {logs / (suite + ".log")}')
    finally:
        if fake:
            fake.terminate()

    failed = [r for r in results if not r[1]]
    print('\n' + '-' * 60)
    for suite, passed, seconds, summary in results:
        print(f'{"PASS" if passed else "FAIL"}  {suite:<10} {seconds:5.0f}s  {summary}')
    print('-' * 60)
    print(f'{len(results) - len(failed)} of {len(results)} suites passed.')
    return 1 if failed else 0


if __name__ == '__main__':
    sys.exit(main())
