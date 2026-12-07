# N.O.V.A. LearnAI — full guide

Setup, configuration, architecture, API and testing. For the overview, see the [README](../README.md).

An adaptive learning platform with two portals.

- **Teachers** create courses identified by a subject code and upload base material for five modules: typed notes or PDF, Word (.docx), PowerPoint (.pptx), .txt or .md files. They publish the Module 1 quizzes (AI-drafted from their material and reviewed by the teacher, or hand-written) and see every student's marks.
- **Students** enter the teacher's **teacher code**, then pick the course from a list of that teacher's published courses (shown with subject code and title). After every published Module 1 quiz is submitted, each student is classified from their cumulative score: **Top** (80% or more), **Average** (50–79.99%) or **Slow** (below 50%). The AI then rewrites Modules 2–5 for that student's level and weak topics, and creates special quizzes from the teacher's material. Every quiz recalculates the cumulative average, and the student is reclassified each time.

```
CAPILEARNAI/
├── be/          Spring Boot 4.1 + MySQL REST API (Java 17+), unit tests, Flyway migrations
├── frontend/    React 19 + Vite 8 single-page app
├── tests/       End-to-end API and browser suites (see tests/README.md)
└── .github/     GitHub workflow that runs every test on each push
```

## Run it the easy way (Windows)

Double-click **`Start NOVA LearnAI.bat`** in this folder. It:

1. Moves any leftover version 1 files into `_v1_removed\`.
2. Checks for Java, Maven and Node.
3. **Runs the quick checks** (backend unit tests, frontend lint and build) if the code changed since they last passed, and asks before starting if any fail.
4. Asks once for the `capilearn_user` MySQL password. It stores the password encrypted with Windows DPAPI in `%LOCALAPPDATA%\CapiLearnAI`, readable only by your Windows account and never inside the project.
5. Makes a random sign-in secret.
6. **Backs up the database** to `Documents\CapiLearnAI backups` (see [Backups](#backups)).
7. Closes a N.O.V.A. LearnAI that is already running, so starting again means restarting.
8. Starts Ollama if it is installed (with as many parallel AI jobs as `$AiJobs`, default 2), then the backend and the frontend, each in its own window.
9. Opens http://localhost:5173 and shows the **teacher sign-up code** (see [Sharing it online](#sharing-it-online)).

Close the two windows to stop it. If you change the MySQL password, double-click **`Reset saved password.bat`**. The database port (3307) and user are set at the top of `start-capilearnai.ps1`.

## Sharing it online

To let students use N.O.V.A. LearnAI from their own phones and PCs, start it as usual, then double-click
**`Share online.bat`**. It:

1. Checks N.O.V.A. LearnAI is running, and offers to install **cloudflared** (Cloudflare's free tunnel program) with
   winget if it is missing. No Cloudflare account, domain or router change is needed.
2. Builds the website, which the backend then serves on port 8080, so the whole site has one address.
3. Opens a Cloudflare quick tunnel and shows a public **https://…trycloudflare.com** address (also copied to the
   clipboard). Send that to your students.

Keep that window open: closing it stops sharing, and the address is new each time. Your laptop must stay on and
online while students use the site.

What protects the site once it is public:

- **Teacher sign-up code.** Only people with the code can create teacher accounts, so students can't make
  themselves teachers. The launcher makes one on first start (kept in `%LOCALAPPDATA%\CapiLearnAI`) and shows it in
  its window and in the sharing window. Start with `start-capilearnai.ps1 -NewTeacherCode` to change it.
- **Sign-in limits.** After 5 wrong passwords for one username from one address, that address waits 15 minutes; a
  username also stops after 20 wrong passwords from anywhere, and one address after 100. One address can create up to
  60 accounts an hour (a class on a school network shares one address). Limits don't apply to the laptop itself.
- The tunnel passes each visitor's address in `X-Forwarded-For`; the backend only believes that header from the
  laptop itself, so nobody can fake an address to dodge the limits.
- Traffic is HTTPS from the student to Cloudflare, and the tunnel from Cloudflare to the laptop is encrypted.

Limits of a quick tunnel: it is meant for testing, with no uptime guarantee and at most 200 requests in progress at a
time. Chat replies are sent as NDJSON rather than server-sent events because quick tunnels hold back event streams.
For a permanent address, set up a named Cloudflare Tunnel with your own domain, or host the app on a server.

## Free public server (always online)

"Share online" needs your laptop switched on. To keep N.O.V.A. LearnAI online all the time at no cost, put it on
an **Oracle Cloud Always Free** server, with the AI on **Groq's free plan**. Your laptop builds the app and uploads
it; the server only runs it.

**One-time setup (about 20 minutes):**

1. **Oracle account:** sign up at cloud.oracle.com/free. Oracle asks for a card to check you are a real person;
   Always Free resources are not charged. Pick a home region near you (it cannot be changed later).
2. **Create the server:** in the Oracle console, *Compute > Instances > Create instance*.
   - Image: *Canonical Ubuntu 24.04*.
   - Shape: *Ampere > VM.Standard.A1.Flex* with 2 OCPUs and 12 GB (the Always Free size). If Oracle says it is
     out of capacity, try another availability domain or try again later, or choose *VM.Standard.E2.1.Micro*
     (AMD, 1 GB, also free and always available; slower, but N.O.V.A. LearnAI adds swap so it fits).
   - Networking: keep "Create new virtual cloud network" and "Assign a public IPv4 address".
   - SSH keys: *Generate a key pair for me* and **save the private key**. You need it to publish.
   - Create, wait until it says *Running*, and note the **Public IP address**.
3. **Open the web ports:** on the instance page, click the subnet, then *Security Lists > Default Security List >
   Add Ingress Rules*: Source CIDR `0.0.0.0/0`, protocol TCP, destination ports `80,443`.
4. **Groq key:** sign up at console.groq.com, then *API Keys > Create API Key*. Keep it private: you paste it into
   the server in the next step, never into the code or a chat.
5. **Optional nicer address:** sign in at duckdns.org, add a name (e.g. `novalearn` for
   `novalearn.duckdns.org`) and copy the token shown at the top. Without it, the site uses the server's IP address
   (`https://152.67.10.20`).
6. **Publish:** double-click **`Publish to server.bat`**. Enter the IP address, choose the private key file, and
   say whether to copy this laptop's courses, accounts and marks. The server then asks for the Groq key and the
   DuckDNS name and token. When it finishes it shows the web address and the teacher sign-up code.

**After that:** double-click `Publish to server.bat` whenever you change the app; data on the server is kept.
`publish-server.ps1 -Reconfigure` changes the Groq key or address; `-ServerSettings` changes the server IP or key.

**What the server setup does** (`deploy/server/deploy.sh`): installs Docker, opens ports 80 and 443 in the
server's own firewall, adds swap on small machines, generates the database, sign-in and teacher-code secrets,
and starts three containers: MySQL, the app, and Caddy, which gets and renews a free Let's Encrypt HTTPS
certificate (for an IP address these are 6-day certificates, renewed automatically). Settings and secrets are in
`/etc/nova/nova.env`, readable only by root. The database is backed up every night to `/var/backups/nova` (the 14
newest are kept). To restore one, on the server:
`gunzip -c /var/backups/nova/<file>.sql.gz | sudo docker compose --project-directory /opt/nova/app --env-file /etc/nova/nova.env exec -T db sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot capilearnai'`.

**Limits of the free setup:**
- **Groq's free plan** allows each model about 1,000 requests and 200,000 tokens a day, and 8,000 tokens a
  minute. N.O.V.A. LearnAI reads less course material per request on the server, waits briefly when Groq is busy,
  and switches to a second model when the first is used up. When both are used up, students and teachers see "The
  free AI limit is used up for now" with when to try again; everything else keeps working. Personalised notes for
  a large class can use up a day's allowance.
- **Oracle may stop an idle Always Free machine** (Oracle's rule: CPU, network and, on Ampere machines, memory all
  under 20% for 7 days). You get an email and can start it again from the console.
- **Privacy:** on the server, course material, students' questions and the class data the teacher assistant uses
  are sent to Groq to generate answers. On the laptop with Ollama, nothing leaves the computer.

## Putting the code on GitHub

Double-click **Upload to GitHub.bat**. The first time it installs Git and the GitHub CLI if they are missing (it asks
first), opens your browser so you can sign in to GitHub, creates a repository called `nova-learnai` (public or private,
your choice) and uploads the project. After that, run it whenever you change something: it saves a new version and
uploads it.

Before every upload it checks that no `.env` files, keys, API keys or database copies are included, and stops if it
finds any. Passwords and keys live outside the project folder (environment variables and `%LOCALAPPDATA%\CapiLearnAI`),
so they are never uploaded. Commits use your GitHub no-reply address, so your real email stays private.

GitHub shows the code; it does not run the site. To let people try it, use **Share online.bat** or the free server above.

## Run it on GitHub (Codespaces)

[![Open in GitHub Codespaces](https://github.com/codespaces/badge.svg)](https://codespaces.new/sanjays2025b-rgb/nova-learnai?quickstart=1)

GitHub Codespaces runs the whole site (server, website and MySQL) on a free cloud computer, so your own PC can be off.
Click the button above (sign in to GitHub first). The first start takes about 5 minutes while it builds; later starts
take about a minute. When it is ready, the file `CODESPACE.md` in the terminal shows the site address and the teacher
sign-up code. Passwords are made up randomly inside the codespace and never stored in the repository.

- **Let others open it:** in the **Ports** tab, right-click port **8080** → **Port Visibility** → **Public**.
- **AI features:** optional. Add a free Groq key (console.groq.com/keys) in GitHub Settings → Codespaces → Secrets as
  `GROQ_API_KEY` for this repository, then restart the codespace. Without it the site runs with AI turned off.
- **Limits:** free GitHub accounts get about 60 hours a month on the 2-core machine. The codespace stops after a
  while without activity in its editor (30 minutes by default, up to 4 hours in Settings → Codespaces), which also
  stops the site. Each codespace has its own empty database. Stop or delete codespaces at github.com/codespaces.
- After changing code inside the codespace: `bash .devcontainer/build.sh && bash .devcontainer/start.sh`.

## Run it by hand (Windows PowerShell)

Prerequisites: JDK 17+ (21 recommended), MySQL 8 running, Node 20+, and [Ollama](https://ollama.com) with a model pulled (`ollama pull qwen3`) for the AI features. Without Ollama, everything else works. Quiz drafting and personalised notes then report that the AI is offline; they never show made-up content.

**Terminal 1: backend.** Use your MySQL app user, not root.

```powershell
cd "$HOME\Desktop\NOVA LearnAI\be"
$env:Path = "$HOME\.m2\wrapper\dists\apache-maven-3.9.16\0daed3be3ebd1c706f0e69e8b07c6b73f5cc4ea3dfce72a8d0ec2e849ca2ddb0\bin;$env:Path"
$env:DB_URL      = "jdbc:mysql://localhost:3307/capilearnai?createDatabaseIfNotExist=true&useUnicode=true&characterEncoding=utf8&connectionTimeZone=UTC"
$env:DB_USERNAME = "capilearn_user"
$env:DB_PASSWORD = "<your app user's password>"
$env:JWT_SECRET  = "<any random string of 32+ characters>"
mvn spring-boot:run
# -> http://localhost:8080
```

**Terminal 2: frontend.**

```powershell
cd "$HOME\Desktop\NOVA LearnAI\frontend"
npm install
npm run dev
# -> http://localhost:5173   (/api is proxied to :8080)
```

**Terminal 3 (optional): AI.** Run `ollama serve`, or start the Ollama app.

Open http://localhost:5173 and choose the **Teacher portal** or the **Student portal**.

**Typical first run**

1. Create a teacher account, which shows your teacher code (e.g. `T-K7P2QX`).
2. Create a course with a subject code (e.g. `BIO101`).
3. Add material to Module 1, then draft a quiz with AI, review it and publish it.
4. Add material to Modules 2–5 (and checkpoint quizzes if you want them).
5. Publish the course.
6. Sign out and create a student account. Enter the teacher code, pick the course, then study Module 1 and take its quizzes.

Tests: double-click **`Run tests.bat`** (backend unit tests, frontend lint and build), or see [Testing](#testing).

## Backups

- **Automatic:** every start backs up the database with `mysqldump` into `Documents\CapiLearnAI backups` (one `.sql` file per backup). The 10 newest are kept, plus the newest of each day for 30 days; older ones are deleted.
- **Any time:** double-click **`Backup database.bat`**.
- **Restore:** stop N.O.V.A. LearnAI, double-click **`Restore database.bat`**, pick a backup by number and type `RESTORE`. Your current data is backed up first (a file ending in `-before-restore.sql`), so a restore can be undone the same way.
- The scripts use the password saved by the launcher and pass it to MySQL through a temporary file that is deleted straight away, never on a command line. `mysqldump.exe` and `mysql.exe` come with MySQL Server; the scripts find them in `Program Files\MySQL`.
- Copy the backups folder to another drive or cloud storage now and then: a backup on the same disk does not survive the disk failing.

## Testing

| What | Where | Runs |
|---|---|---|
| Backend unit tests | `be/src/test` | `Run tests.bat`, the launcher when code changed, and GitHub |
| Frontend lint and build | `frontend/` | `Run tests.bat`, the launcher when code changed, and GitHub |
| End-to-end API and browser suites | `tests/` | GitHub on every push; on your PC against a separate test database |

`tests/README.md` explains the end-to-end suites and how to run them locally. To run everything automatically on every push, put the project in a GitHub repository: `.github/workflows/tests.yml` then starts a throw-away MySQL, the backend, the frontend and a fake AI, and runs all suites. Results appear under the repository's **Actions** tab.

### Database migrations (Flyway)

The schema is managed by [Flyway](https://flywaydb.org). Migrations live in `be/src/main/resources/db/migration` and run automatically when the backend starts; Flyway records each one in the `flyway_schema_history` table.

- `V1__baseline.sql` is the full schema (what used to be CapiLearnAI schema version 4).
- **To change the schema**, add a new file such as `V2__add_due_dates.sql` with the SQL. Never edit a migration that has already run: Flyway checks their checksums and refuses to start if one changed.
- **Databases from before Flyway** are first brought to version 4 by `LegacySchemaUpgrader` (the steps below), then Flyway records them as its baseline without running `V1`. Nothing else changes in them.

### Upgrading an existing database

**From version 3:** on first start the backend adds the chat columns to `assistant_messages` (conversation, message kind and practice-question data). Nothing is removed. Earlier assistant answers stay in the database but are not shown in the new chat, which starts empty.

**From version 2 (email sign-in):** on first start, every existing account gets a username made from its email (the part before `@`, e.g. `meera@school.test` becomes `meera`; a clash gets a number, e.g. `meera2`). Passwords, courses and marks are kept. The backend window lists the new usernames once, under "Sign-in now uses usernames".

**From version 1:** on first start the backend detects the version 1 tables, which held the single sample Python course. It removes them and creates the version 2 schema. Old accounts and attempts are not carried over, because they belonged to the sample course. The `capilearn_user` account needs `CREATE`, `DROP`, `ALTER` and `REFERENCES` on the `capilearnai` database for this step, as well as the usual data privileges.

## Configuration

All settings are environment variables. No secrets are stored in the repository.

| Variable | Default | Purpose |
|---|---|---|
| `DB_URL` | `jdbc:mysql://localhost:3306/capilearnai?...` | JDBC URL (use port 3307 if that is where your MySQL listens) |
| `DB_USERNAME` | *(none)* | MySQL user: your app user, never root |
| `DB_PASSWORD` | *(empty)* | MySQL password |
| `JWT_SECRET` | *(none)* | HMAC signing key of 32+ bytes. If unset, a random key is used and sessions reset on restart. |
| `JWT_EXPIRATION_MINUTES` | `720` | Token lifetime |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173,http://127.0.0.1:5173` | Allowed browser origins |
| `AI_PROVIDER` | `ollama` | `ollama`, `openai` (or `groq`) for a hosted OpenAI-style service, or `none` to switch the AI off |
| `OPENAI_BASE_URL` | `https://api.groq.com/openai/v1` | Hosted AI service address |
| `OPENAI_API_KEY` | *(none)* | Hosted AI key (environment only; the server keeps it in `/etc/nova/nova.env`) |
| `OPENAI_MODELS` | `openai/gpt-oss-120b,qwen/qwen3.8-27b` | Hosted models, best first; the next one is used when one is busy or used up |
| `AI_MAX_MATERIAL_CHARS` | `18000` | Course material the AI reads per module (the server uses 12000) |
| `TRUSTED_PROXIES` | this computer | Address of a front-end proxy whose `X-Forwarded-For` is believed (regex) |
| `OLLAMA_BASE_URL` | `http://localhost:11434` | Ollama server |
| `OLLAMA_MODEL` | `qwen3` | Model name or prefix. `qwen3` resolves to an installed tag such as `qwen3:8b`. |
| `AI_TIMEOUT_SECONDS` | `300` | Per-request generation timeout |
| `AI_PARALLEL_JOBS` | `2` | AI jobs (notes, quizzes) running at once. Match Ollama's `OLLAMA_NUM_PARALLEL`. |
| `TEACHER_SIGNUP_CODE` | *(empty)* | When set, new teacher accounts need this code. The launcher sets it. |
| `FRONTEND_DIST` | `../frontend/dist` | Built website the backend serves (relative to `be`) |
| `PORT` | `8080` | HTTP port |
| `VITE_API_BASE_URL` (frontend) | *(empty)* | API origin for production builds served separately |

Uploads are limited to 20 MB per file.

## How it works

### Look and feel

The app opens in the **HUD** look: a dark command-console interface with glowing cyan panels, corner brackets and a faint grid. The **HUD / Classic** button (top right on the welcome and sign-in pages, next to your name in the sidebar) switches to the original light/dark look; the choice is remembered on that device. Decorative motion stops when the computer asks for reduced motion. The HUD fonts (Orbitron and Rajdhani, SIL Open Font License) are bundled in `frontend/src/assets/fonts`, so nothing is downloaded from the web. The theme lives in `frontend/src/styles/hud.css`, scoped to `[data-theme='hud']`.

### Roles and access

- **Username and password.** Accounts sign in with a username (3–30 characters: letters, numbers, `.`, `_`, `-`). Usernames ignore capital letters and each one can be used only once, across both portals. Each portal only signs in its own role, so a student who tries the teacher portal is told to use the student portal.
- **Separate APIs.** `/api/teacher/**` requires the TEACHER role and `/api/student/**` requires the STUDENT role.
- **Owner-only data.** Every query is scoped to the signed-in user. Another teacher's course, or another student's quiz or attempt, answers 404, so its existence isn't revealed.

### Courses and joining

- **Teacher code.** Each teacher has a unique code, `T-` plus six characters, drawn from an alphabet without look-alike characters.
- **Subject code.** It is unique per teacher, and it can't be changed once students have joined.
- **Joining.** A student enters the teacher code (case-insensitive) and picks one of that teacher's published courses. Courses already joined are marked, and joining twice returns 409.
- **Publishing.** A course can be published once Module 1 has material and at least one published quiz.

### Material

- **Notes** are stored as text.
- **Files** are stored as uploaded. Their text is extracted with PDFBox (PDF) and Apache POI (.docx, .pptx), so the AI can use it.
- **Legacy formats.** `.doc` and `.ppt` files are refused with a hint to save them as `.docx` or `.pptx`.
- **Scanned PDFs** without a text layer are accepted, but marked "no readable text".

### Quizzes

| Kind | Who makes it | Who takes it |
|---|---|---|
| BASELINE (Module 1) | Teacher, hand-written or AI draft → teacher reviews → publish | Everyone. It decides the first classification. |
| CHECKPOINT (Modules 2–5) | Teacher, same flow | Everyone in that module |
| SPECIAL (Modules 2–5) | AI, from the teacher's material for that module, per student | Only that student. The teacher can see it on the student's page. |

- **Python coding questions.** Besides multiple choice, a teacher can add a coding question: a prompt, starter code
  and tests (Python `assert` lines, with `output()` giving what the student's code printed). The editor has a box to
  try the tests with a model solution. Students write and run their code in the browser (Python compiled to
  WebAssembly with Pyodide, loaded from the jsDelivr CDN or, if that is blocked, from this server), see each test
  pass or fail, and submit. Code runs in a separate worker with a 5-second limit, so an endless loop can't freeze the
  page. A coding answer counts as correct when every test passes; the code is saved for the teacher and the AI.
- **AI drafts** are validated before they are saved. Each question needs exactly 4 distinct options and a valid correct answer, and duplicates are dropped. Option order is shuffled, so the correct answer isn't always "A".
- **Locking.** A quiz that students have submitted can't be edited or unpublished.
- **One submission per quiz.** Each quiz can be submitted once. This is enforced by a row lock on the enrollment, an existence check and a unique key.

### Classification

- **Cumulative score.** It counts correct answers over all answered questions, across every quiz in the course.
- **When it starts.** A student is first classified once every published Module 1 quiz has been submitted, so the number of quizzes in the baseline is up to the teacher.
- **Reclassification.** After that, the level is recalculated after every submission and each change is recorded in the tier history.
- **Late Module 1 quizzes.** If the teacher publishes another Module 1 quiz later, students who are already classified stay classified and keep access to Module 2.

### Personalised modules (2–5)

- **When notes are written.** The first time a student opens an unlocked module, a background job writes their notes. They are rewritten automatically when the student's level changes or when the teacher's material changes.
- **What the prompt contains.**
  - The teacher's material for the module
  - The student's real numbers: cumulative %, correct/answered, weak topics, and recent mistakes
  - A style for the student's level
- **Special quizzes by level.**

  | Level | Special quizzes |
  |---|---|
  | Top | 1 quiz × 5 HARD questions |
  | Average | 1 quiz × 5 MEDIUM questions |
  | Slow | 2 quizzes × 4 EASY questions |

  Unsubmitted special quizzes are replaced on regeneration. Submitted ones are kept.
- **Ready sooner.** When a student submits a quiz, their next module starts being written straight away, so it is often ready when they open it.
- **Progress while writing.** Generation runs outside the database transaction on background workers (`AI_PARALLEL_JOBS`, default 2), and row locks stop two workers doing the same job. The page shows progress and refreshes by itself.
- **Failures** are shown with the reason and a "Try again" button. They are never hidden.
- **Restarts.** A job interrupted by a restart is marked failed at startup instead of spinning forever.
- **Unlocking.** A module unlocks when every quiz in the previous module is submitted. Once a student has started a module it stays open.

### Marks portal (teachers)

**Marks** in the teacher menu shows every course with its student count, class average and a bar of levels. Picking a course opens:

- **Summary:** students, class average (every answer in the course pooled) and median student, top performers and students needing support.
- **Score distribution** of cumulative marks in 10-point bands, and **topics across the class**, weakest first, with how many students each topic is weak for.
- **Gradebook:** one row per student, one column per published teacher quiz grouped by module (or one column per module with **By module**), plus AI practice, cumulative mark, level and rank. Marks are shaded 80%+ / 50–79% / below 50% and always show the number; hovering shows the exact score and date. Sort by any column, filter by level, search by name, and click a name for the full breakdown. **Download CSV** saves the gradebook for Excel or Google Sheets.
- **Quiz analysis:** for each quiz, how many submitted, the average, the range, and the three questions most often answered wrongly.

AI special quizzes differ per student, so they are summarised in the AI practice column instead of getting columns of their own. Ranks share a place on equal marks (1, 1, 3); students who have not answered anything get no rank.

### AI check (teachers)

**AI check** in the teacher menu runs the AI models installed in Ollama through N.O.V.A. LearnAI's real tasks and times
them: writing quiz questions as valid JSON from the material, writing personalised notes, answering a course question
from the material, answering a study question from another subject (maths), and giving hints rather than answers
during a graded quiz. Each answer gets simple automatic checks (for example "did it refuse?", "did it give away the
answer?", "is there LaTeX?"), and you can read every answer yourself. It recommends the model that passes most checks,
then the fastest, and says how to switch (`$OllamaModel` in `start-capilearnai.ps1`). A check takes a few minutes per
model and slows other AI work, so run it when students aren't busy. **Download report** saves the results.

### NOVA voice assistant (both portals)

Both portals have **Ask NOVA**: a floating button that opens the assistant in a side panel. Press **Talk**, ask out
loud, and NOVA answers out loud, then listens for the next question until you say "stop", press Stop or stay silent.
The speaker button reads answers to typed questions aloud too. In voice mode the AI keeps answers short and plain so
they sound natural.

- **Students:** the study assistant below, plus spoken commands: "quiz me", then answer with "A", "B", "C" or "D";
  "open module 2", "open my weak topics", "open my study plan", "open my marks"; "new chat"; "stop".
- **Teachers:** a teaching assistant that answers from the same data as the Marks page: who needs help, which topics
  to reteach, how a quiz went, how classes compare. It can also draft lesson ideas or messages. On a course page it
  lists that course's students one by one; elsewhere it summarises every course. Spoken commands: "open marks",
  "open AI check", "open <course name>", "open the students of <course name>". Teacher chats are kept in the browser
  tab only, not in the database.
- **How voice works:** it uses the browser's own speech features, so there is nothing to install and no key. Speaking
  answers works in every modern browser. Listening works in Chrome, Edge, Safari and on Android; **Firefox has no
  speech input**, so the Talk button is hidden there and typing still works. In Chrome and Edge the browser sends
  the recording to Google's or Microsoft's speech service to turn it into text; the text then goes only to
  N.O.V.A. LearnAI. The browser asks for microphone permission the first time.

### AI study assistant

Students reach it from a floating **Ask NOVA** button on every course page (it opens a side panel that knows which module or quiz is open) or from **AI study assistant** in the menu (full page with a module picker). Both show the same conversation.

- **Real conversation.** The last 12 turns are sent with each message, so follow-ups like "simpler please" work. **New chat** (the + button) starts over. Conversations are stored per student and course.
- **Live typing.** Replies stream word by word from `POST /api/student/assistant/chat` (NDJSON for the browser, server-sent events for clients that ask for `text/event-stream`). **Stop** ends a reply and keeps what was written, marked *(stopped)*. Any `<think>` text from the model is removed before it reaches the student.
- **Grounded answers.** Every message carries the student's real data (level, cumulative %, weak topics, recent mistakes) and the material for what is open: the teacher's material plus the student's personalised notes for a module, or the student's mistakes on a submitted quiz.
- **Quiz me.** A one-question practice quiz at the student's level (Top HARD, Average MEDIUM, Slow or unclassified EASY), written from the chosen module's material and avoiding recent repeats. The answer is checked by the server, which only reveals it after the student picks. Practice questions never count toward marks.
- **Hints first.** A switch that tells the AI to guide with questions and hints instead of giving the answer straight away.
- **Quiz lock.** While a graded quiz is open and not submitted, the assistant is told about it but is never sent its questions, and it gives hints about the topic only.
- Links elsewhere open the assistant with a question ready: **Explain my mistakes** on a quiz result, **Ask the assistant** on the study plan, and **Explain it** or **Practise** on a weak topic.

### Architecture

```
React SPA ──JSON──> Controllers ──> Services (@Transactional) ──> Repositories ──> MySQL
                                       │
                                       ├──> Domain (pure Java): AdaptiveClassifier, ModuleProgressPolicy,
                                       │    QuizGrader, TopicAnalytics, RecommendationEngine
                                       └──> AI: prompts + JSON parser (pure Java), Ollama client,
                                            async jobs (QuizDraftJob, PersonalizationJob)
```

Backend packages: `auth`, `user`, `teacher` (teacher APIs), `course` (courses, modules, materials, quizzes), `material` (text extraction), `learning` (student flow, grading, analytics), `ai`, `assistant`, `security`, `config`, `common`.

## Database

The tables are:

| Area | Tables |
|---|---|
| Accounts | `users` (with `username` and `teacher_code`) |
| Course structure | `courses`, `course_modules`, `topics` |
| Material | `module_materials`, `material_files` |
| Quizzes | `quizzes`, `questions`, `answer_options` |
| Student progress | `enrollments`, `quiz_attempts`, `attempt_answers`, `tier_history` |
| Personalisation | `personalized_modules` |
| AI assistant | `assistant_messages` |
| Versioning | `flyway_schema_history` (and the older `schema_version`, kept for databases made before Flyway) |

See `be/src/main/resources/db/migration`. Flyway applies it automatically on startup. Deleting a course cascades to everything under it, but a course with enrolled students can't be deleted.

## API

All responses use `{ success, data, error: { code, message, fieldErrors } }`.

**Auth.**

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/auth/register` | Register with `fullName`, `username`, `password` and `role`: STUDENT or TEACHER (plus `teacherSignupCode` when required) |
| POST | `/api/auth/login` | Sign in with `username`, `password` and `role` (limited per address and username; 429 when exceeded) |
| GET | `/api/auth/options` | Whether teacher sign-up needs a code |
| GET | `/api/auth/me` | Current user |

**Teacher.** All paths below start with `/api/teacher`.

| Method | Path | Purpose |
|---|---|---|
| GET, POST | `/courses` | List or create courses |
| GET, PUT, DELETE | `/courses/{id}` | Read, update or delete a course |
| POST | `/courses/{id}/publish`, `/courses/{id}/unpublish` | Open or close the course to students |
| GET, PUT | `/modules/{id}` | Read or rename a module |
| POST | `/modules/{id}/notes` | Add a typed note |
| POST | `/modules/{id}/files` | Upload a file (multipart `file`, optional `title`) |
| PUT | `/materials/{id}` | Edit a note |
| PATCH | `/materials/{id}` | Rename material |
| DELETE | `/materials/{id}` | Delete material |
| GET | `/materials/{id}/file` | Download the original file |
| POST | `/modules/{id}/quizzes` | Create a blank quiz |
| POST | `/modules/{id}/quizzes/generate` | AI draft. Returns 202, then poll the quiz. |
| GET, PUT, DELETE | `/quizzes/{id}` | Read, edit or delete a quiz |
| POST | `/quizzes/{id}/publish`, `/quizzes/{id}/unpublish` | Show or hide a quiz to students |
| GET | `/courses/{id}/students` | Roster with marks |
| GET | `/marks` | Marks overview: every course with student count, class average and levels |
| GET | `/courses/{id}/gradebook` | Gradebook: every student's mark on every quiz, module marks, ranks, quiz statistics with the most-missed questions, class topic accuracy and the score distribution |
| GET | `/courses/{id}/students/{studentId}` | One student's full breakdown |
| GET | `/ai-check` | AI check: installed models, model in use, parallel jobs, last run |
| POST | `/ai-check` | Start a check of `{ models: [...] }`. Returns 202; 409 while one is running. |
| GET | `/ai-check/runs/{id}` | Progress and results of a check |
| GET | `/assistant/status` | Whether NOVA (the AI) is available |
| POST | `/assistant/chat` | Ask NOVA about your classes: `message`, recent `history` turns, optional open `courseId`, `voice`. Streams like the student chat. |

**Student.** All paths below start with `/api/student`.

| Method | Path | Purpose |
|---|---|---|
| GET | `/courses` | Joined courses |
| GET | `/teachers/{teacherCode}/courses` | That teacher's published courses, for the picker |
| POST | `/enrollments` | Join with `{ teacherCode, subjectCode }` |
| GET | `/courses/{id}/overview` | Course overview |
| GET | `/courses/{id}/modules/{position}` | Module, with personalised notes if any |
| POST | `/courses/{id}/modules/{position}/personalization` | Regenerate personalised notes |
| GET | `/materials/{id}/file` | Download a teacher file |
| GET | `/courses/{id}/analytics` | Marks and topic analytics |
| GET | `/courses/{id}/weak-topics` | Weak topics |
| GET | `/courses/{id}/recommendations` | Recommendations |
| GET | `/courses/{id}/attempts` | Attempt history |
| GET | `/quizzes/{id}` | Quiz without answers |
| POST | `/quizzes/{id}/submissions` | Submit answers: `optionId` for multiple choice, or `code`, `testsPassed`, `testsTotal` for coding questions |
| GET | `/attempts/{id}` | Attempt result |
| GET | `/assistant/conversation` | Load a chat (`?courseId=&conversationId=`; without an id, the latest one) with AI status |
| POST | `/assistant/chat` | Send a message (`voice: true` for short spoken replies); the reply streams back as events `start`, `delta`, `done` or `error`: one JSON object per line with `Accept: application/x-ndjson`, otherwise `text/event-stream` |
| POST | `/assistant/practice` | Add a "Quiz me" question to the chat (`courseId`, `conversationId`, optional `topicId`, page context) |
| POST | `/assistant/practice/{messageId}/answer` | Answer a practice question once (`optionIndex`); returns right/wrong and the explanation |
| POST, GET | `/assistant/messages` | Older one-shot assistant (kept for compatibility) |
| GET | `/assistant/status` | AI status |
| GET | `/assistant/topics` | Topics for the assistant (`?courseId=`) |

## Known limitations

- **AI output** depends on the local model. Drafts are structurally validated, and teachers review baseline and checkpoint quizzes before publishing, but per-student special quizzes and notes are not reviewed one by one. Their content comes only from the teacher's material, and students are told to check the original if something looks wrong.
- **Generation speed.** Two AI jobs run at once by default, and the next module starts as soon as a quiz is submitted, but a whole class opening modules together still queues. On a laptop-class model each set of notes takes from tens of seconds to a few minutes; use **AI check** to compare models, and a smaller model (such as `qwen3:4b`) if it is good enough.
- **Coding answers are checked in the student's browser.** The tests run on the student's device, and the server trusts the number of tests they report as passed. A student who knows web development could fake a pass. The submitted code is saved, so a teacher can look at it, but treat coding marks as practice rather than exam grades.
- **Sharing online uses a quick tunnel from the laptop.** The site is only up while the laptop and the sharing window are, the address changes each time, and quick tunnels have no uptime guarantee.
- **No OCR.** Scanned PDFs without a text layer can't be read.
- **Empty modules stay locked behind.** A module with no quizzes at all (no checkpoint, and no special quiz because the AI was offline) is never "completed", so the next module stays locked until a quiz exists.
- **Chat replies** need the AI to be running. When it is offline the chat says so and the rest of the app keeps working. A very long chat only sends its last 12 turns to the model.
- **No account management yet.** There is no password reset or admin console.
- **Sign-in limits are kept in memory**, so they reset when the backend restarts.
- **Voice depends on the browser.** No speech input in Firefox; speech recognition in Chrome and Edge needs the
  internet and uses Google's or Microsoft's service; voices and accents depend on what the device has installed.
