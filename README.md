<div align="center">

# N.O.V.A. LearnAI

### Every student gets the course they need.

An adaptive learning platform that places each student by their real quiz results, then uses AI to rewrite the rest of
the course for their level, with a voice assistant, in-browser Python exercises and a live gradebook for teachers.

[![Open in GitHub Codespaces](https://github.com/codespaces/badge.svg)](https://codespaces.new/sanjays2025b-rgb/nova-learnai?quickstart=1)

![Java 17+](https://img.shields.io/badge/Java-17%2B-orange?logo=openjdk&logoColor=white)
![Spring Boot 4](https://img.shields.io/badge/Spring%20Boot-4-6DB33F?logo=springboot&logoColor=white)
![React 19](https://img.shields.io/badge/React-19-61DAFB?logo=react&logoColor=black)
![MySQL 8](https://img.shields.io/badge/MySQL-8-4479A1?logo=mysql&logoColor=white)
![Gemini / Groq / Ollama](https://img.shields.io/badge/AI-Gemini%20%7C%20Groq%20%7C%20Ollama-8E75B2)

![N.O.V.A. LearnAI landing page](docs/screenshots/landing.png)

</div>

## The problem

In most classrooms every student gets the same notes and the same quizzes, whether they are racing ahead or falling
behind. Teachers know who needs help, but rewriting material for every level by hand is impossible.

## How N.O.V.A. LearnAI solves it

The teacher uploads their material once. Every student takes the same Module 1 quizzes, and their real results decide
what happens next:

```mermaid
flowchart LR
    A[Teacher uploads<br/>notes, PDF, Word, PowerPoint] --> B[Module 1<br/>same for everyone]
    B --> C{Cumulative score}
    C -->|80% or more| D[Top performer<br/>deeper notes, challenge quizzes]
    C -->|50 to 79%| E[Average<br/>guided notes and practice]
    C -->|below 50%| F[Needs support<br/>simpler notes, extra practice]
    D & E & F --> G[Modules 2 to 5<br/>rewritten by AI for each student]
    G -->|every quiz updates the score| C
```

Students are re-placed after every quiz, so the course keeps adapting as they improve.

## Features

**For students**
- **Personalised path:** Modules 2–5 are rewritten for your level and your weak topics, with special quizzes.
- **NOVA study assistant:** ask about your course by typing or by voice; answers stream in and can be read aloud.
- **Python in the browser:** coding exercises run instantly with Pyodide and are checked by automatic tests.
- **Progress at a glance:** cumulative score, topic mastery, weak topics and a study plan.

**For teachers**
- **One upload, five modules:** typed notes or PDF, Word, PowerPoint, text and Markdown files.
- **AI-drafted quizzes** from your own material that you review before publishing, plus Python coding questions.
- **Live gradebook:** class average, score distribution, top performers, students who need support and the weakest
  topics across the class, with CSV export.
- **NOVA teacher assistant:** ask "who needs help this week?" and get answers grounded in your real class data.
- **AI check:** test which AI model runs best and fastest on your machine.

## Screenshots

| Teacher: live gradebook | Student: personalised dashboard |
|---|---|
| ![Teacher marks dashboard](docs/screenshots/teacher-marks.png) | ![Student dashboard placed as top performer](docs/screenshots/student-dashboard.png) |
| **Student: Python exercise checked in the browser** | **Teacher: course and adaptive modules** |
| ![Python exercise with passing tests](docs/screenshots/python-exercise.png) | ![Teacher course page](docs/screenshots/teacher-course.png) |

## Tech stack

| Layer | Technology |
|---|---|
| Backend | Java 17+ (21 recommended), Spring Boot 4, Spring Security with JWT, Flyway, Apache PDFBox and POI for uploads |
| Database | MySQL 8 |
| Frontend | React 19, Vite, Pyodide (Python in the browser), Web Speech API (voice) |
| AI | Any OpenAI-compatible service (Google Gemini or Groq, both with free tiers) or a local model with Ollama |
| Hosting | GitHub Codespaces (one click), Docker Compose with Caddy for a server, or a Cloudflare tunnel from a laptop |
| Quality | 170+ unit tests and 16 end-to-end API and browser suites (Playwright) |

Security basics are built in: passwords are hashed, secrets only come from environment variables, sign-in attempts are
rate-limited, teacher sign-up needs a code, and the AI streams answers without exposing keys to the browser.

## Try it

**In the cloud, with nothing to install:** click **Open in GitHub Codespaces** above. The site builds itself, starts
MySQL, and shows the site address and a teacher sign-up code in the terminal. Add a free
[Gemini API key](https://aistudio.google.com/apikey) as the Codespaces secret `GEMINI_API_KEY` to turn on the AI.

**On Windows:** install Java 17 or newer, MySQL, Node.js and optionally [Ollama](https://ollama.com), then double-click
`Start NOVA LearnAI.bat`.

The [full guide](docs/GUIDE.md) covers setup, configuration, the API, the database, testing and deployment.

## Project structure

```
be/          Spring Boot REST API, unit tests, Flyway migrations
frontend/    React single-page app
tests/       End-to-end API and browser test suites
deploy/      Docker Compose and server scripts
docs/        Full guide and screenshots
```

---

<div align="center">

Built by **Sanjay S** · [GitHub](https://github.com/sanjays2025b-rgb)

</div>
