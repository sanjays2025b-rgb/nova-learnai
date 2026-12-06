# N.O.V.A. LearnAI tests

There are three layers of tests. All of them run automatically on GitHub for every push (see
`.github/workflows/tests.yml`), and the first two also run on your PC.

| Layer | What it covers | How to run it |
|---|---|---|
| Backend unit tests | Grading (including coding answers), classification, gradebook maths, prompts, AI-check scoring, sign-in limits, security, schema upgrades (`be/src/test`) | `cd be; mvn test` |
| Frontend checks | Lint and production build | `cd frontend; npm run lint; npm run build` |
| End-to-end suites | The real app through its API and in a real browser (this folder) | `python tests/run_all.py` (see below) |

**On Windows:** double-click **Run tests.bat** to run the first two layers. **Start NOVA LearnAI.bat** also runs
them by itself whenever the code has changed since the last passing run, and asks before starting the app if
something fails.

## End-to-end suites

| Suite | Checks |
|---|---|
| `api_core.py` | Accounts, courses, uploads, quizzes, classification, personalised modules, access rules |
| `api_chat.py` | Study assistant: streaming, memory, hints-first mode, quiz lock, practice questions |
| `api_marks.py` | Marks portal: every number of a class with known answers, access rules |
| `ui_core.py` | Teacher and student portals in a browser |
| `ui_chat.py` | The chat bubble and assistant page in a browser |
| `ui_marks.py` | The Marks page in a browser, including the CSV download |
| `ui_theme.py` | The HUD and Classic looks on the main pages, the theme switch and reduced motion |
| `api_code.py` | Python coding questions: teacher editor rules, grading, review, analytics |
| `api_ai_jobs.py` | Parallel AI jobs: a class opening modules at once, no duplicate work |
| `api_ai_check.py` | The teacher's AI check: models, tasks, scoring, recommendation, one run at a time |
| `api_public.py` | Sharing online: the site served by the backend, teacher sign-up code, sign-in and sign-up limits, NDJSON chat |
| `ui_code.py` | Writing and running Python in the browser (real Pyodide), time limit, submitting, review |
| `ui_ai_check.py` | The AI check page: running, results, recommendation, report download |
| `api_teacher_assistant.py` | The teacher's NOVA assistant: answers from the class marks, memory, voice mode, privacy between teachers |
| `api_hosted_ai.py` | The hosted AI connection used on the public server (start the backend with `AI_PROVIDER=openai OPENAI_BASE_URL=http://127.0.0.1:11434/v1 OPENAI_API_KEY=test-key`): streaming, JSON, falling back to the second model, the "limit used up" message. Skips itself otherwise. |
| `ui_voice.py` | Voice in both portals with a stand-in microphone and speaker: questions, "quiz me", answering by letter, spoken navigation, read aloud, blocked mic |

They create teachers, students and courses, so **never point them at your real database.** They also need the
fake AI (`fake_ai.py`) instead of Ollama, so results do not depend on a model.

### Running them on your own machine

1. Create an empty test database and a user for it in MySQL (as an admin user):
   ```sql
   CREATE DATABASE capilearnai_test CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
   CREATE USER 'capi_test'@'localhost' IDENTIFIED BY '<choose a password>';
   GRANT ALL ON capilearnai_test.* TO 'capi_test'@'localhost';
   ```
2. Install the tools once: `python -m pip install -r tests/requirements.txt` then `python -m playwright install chromium`.
3. Start the fake AI: `python tests/fake_ai.py 11434 1` (stop Ollama first, or use another port and set
   `CAPI_FAKE_AI` and `OLLAMA_BASE_URL` to match).
4. Start the backend against the test database, in its own terminal (PowerShell):
   ```powershell
   $env:DB_URL = 'jdbc:mysql://localhost:3307/capilearnai_test?useUnicode=true&characterEncoding=utf8&connectionTimeZone=UTC'
   $env:DB_USERNAME = 'capi_test'; $env:DB_PASSWORD = '<the password>'
   $env:JWT_SECRET = -join ((48..57) + (97..122) | Get-Random -Count 40 | ForEach-Object { [char]$_ })
   $env:OLLAMA_BASE_URL = 'http://127.0.0.1:11434'
   $env:TEACHER_SIGNUP_CODE = 'TEST-CODE'
   cd frontend; npm run build; cd ..\be; mvn spring-boot:run
   ```
   (`npm run build` makes the site that the backend serves on port 8080; `api_public.py` checks it.)
5. Start the frontend: `cd frontend; npm run dev`.
6. Run the suites: `$env:CAPI_E2E = '1'; $env:CAPI_TEACHER_CODE = 'TEST-CODE'; python tests/run_all.py` (add `--api-only` to skip the browser, or a word
   such as `marks` to run only matching suites).

Screenshots and logs go to `tests/output/`. Settings such as other ports are in `config.py`.

### Adding a test

- A new API check: add a `check(...)` line to the matching `api_*.py`, or a new `api_<area>.py` and list it in
  `run_all.py`. `helpers.py` has `call`, `register`, `submit` and a class with known marks.
- A new browser step: follow the pattern in `ui_*.py` (each step ends with `ok('what the user can now do')`).
- Backend logic with no database belongs in a JUnit test under `be/src/test`.
