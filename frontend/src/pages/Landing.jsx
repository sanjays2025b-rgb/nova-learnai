import Icon from '../components/Icon'
import ThemeToggle from '../components/ThemeToggle'

const PORTALS = [
  {
    role: 'student',
    icon: 'cap',
    title: 'Student portal',
    text: 'Enter your teacher’s code, pick their course, study Module 1, and get modules 2–5 rewritten for your level.',
    points: ['Join with your teacher’s code', 'Personalised notes and special quizzes', 'Your cumulative score, always up to date'],
  },
  {
    role: 'teacher',
    icon: 'school',
    title: 'Teacher portal',
    text: 'Create a course with a subject code, upload the base material for five modules, and follow every student’s marks.',
    points: ['Notes, PDF, Word and PowerPoint uploads', 'AI-drafted quizzes you review and publish', 'Marks, levels and weak topics per student'],
  },
]

const STEPS = [
  { icon: 'upload', title: 'Teacher uploads', text: 'Base material for Modules 1–5 and the Module 1 quizzes.' },
  { icon: 'target', title: 'Students take Module 1', text: 'Their combined score places them as Top (80%+), Average (50–79%) or Slow (below 50%).' },
  { icon: 'sparkles', title: 'AI adapts Modules 2–5', text: 'Each student gets notes and special quizzes written for their level and weak topics.' },
  { icon: 'refresh', title: 'Always re-assessed', text: 'Every quiz updates the cumulative average and the level, and the notes follow.' },
]

export default function Landing() {
  return (
    <div className="landing">
      <header className="landing-top">
        <a href="#/" className="brand">
          <span className="brand-mark" aria-hidden>
            N
          </span>
          <span className="brand-name">
            N.O.V.A.<span className="brand-accent"> LearnAI</span>
          </span>
        </a>
        <ThemeToggle />
      </header>

      <section className="landing-hero">
        <div className="hud-emblem" aria-hidden>
          <span className="hud-ring hud-ring-1" />
          <span className="hud-ring hud-ring-2" />
          <span className="hud-ring hud-ring-3" />
          <span className="hud-core">N</span>
        </div>
        <p className="hud-status" aria-hidden>
          <span className="hud-dot" /> Learning system online
        </p>
        <p className="eyebrow">Adaptive learning for classrooms</p>
        <h1>Every student gets the course they need.</h1>
        <p className="landing-lead">
          Teachers provide the material once. N.O.V.A. LearnAI places each student by their real Module 1 results and adapts the rest of
          the course to them.
        </p>
      </section>

      <section className="portal-grid" aria-label="Choose your portal">
        {PORTALS.map((p) => (
          <article key={p.role} className={`portal-card portal-${p.role}`}>
            <span className="portal-icon" aria-hidden>
              <Icon name={p.icon} size={26} />
            </span>
            <h2>{p.title}</h2>
            <p className="muted">{p.text}</p>
            <ul className="portal-points">
              {p.points.map((point) => (
                <li key={point}>
                  <Icon name="check" size={15} strokeWidth={2.4} />
                  {point}
                </li>
              ))}
            </ul>
            <div className="portal-actions">
              <a className="btn btn-primary btn-md" href={`#/${p.role}/login`}>
                <span>Sign in</span>
                <Icon name="arrowRight" size={16} />
              </a>
              <a className="btn btn-secondary btn-md" href={`#/${p.role}/register`}>
                <span>Create account</span>
              </a>
            </div>
          </article>
        ))}
      </section>

      <section className="landing-steps" aria-label="How it works">
        <h2 className="section-title">How it works</h2>
        <ol className="steps">
          {STEPS.map((s, i) => (
            <li key={s.title} className="step">
              <span className="step-number">{i + 1}</span>
              <Icon name={s.icon} size={20} />
              <strong>{s.title}</strong>
              <p className="muted small">{s.text}</p>
            </li>
          ))}
        </ol>
      </section>
    </div>
  )
}
