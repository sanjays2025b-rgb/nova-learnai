import { useEffect, useState } from 'react'
import { api } from '../lib/api'
import { useAuth } from '../context/AuthContext'
import { navigate } from '../lib/router'
import Icon from '../components/Icon'
import ThemeToggle from '../components/ThemeToggle'
import { Alert, Button } from '../components/ui'

const PORTAL = {
  student: {
    role: 'STUDENT',
    title: 'Student portal',
    icon: 'cap',
    headline: 'Learning that adapts to you.',
    lead: 'Join your teacher’s course, take the Module 1 quizzes, and the rest of the course is written for your level.',
    highlights: [
      { icon: 'key', title: 'Join with one code', text: 'Enter your teacher’s code and pick their course from the list.' },
      { icon: 'target', title: 'Placed by real results', text: 'Top, Average or Slow, from your combined Module 1 score.' },
      { icon: 'sparkles', title: 'Modules 2–5 made for you', text: 'Personalised notes and special quizzes on your weak topics.' },
    ],
  },
  teacher: {
    role: 'TEACHER',
    title: 'Teacher portal',
    icon: 'school',
    headline: 'Teach once. Every student gets their version.',
    lead: 'Upload your material for five modules. You get a teacher code to share, and every student’s marks in one place.',
    highlights: [
      { icon: 'upload', title: 'Your material', text: 'Typed notes or PDF, Word and PowerPoint files.' },
      { icon: 'edit', title: 'You approve the quizzes', text: 'The AI drafts questions from your material; you edit and publish.' },
      { icon: 'users', title: 'See your students', text: 'Cumulative marks, levels and weak topics for each student.' },
    ],
  },
}

function Field({ label, error, ...props }) {
  return (
    <label className="field">
      <span className="field-label">{label}</span>
      <input className={`input ${error ? 'input-error' : ''}`} aria-invalid={!!error} {...props} />
      {error && <span className="field-error">{error}</span>}
    </label>
  )
}

export default function AuthPage({ role, mode }) {
  const { login, register, sessionMessage } = useAuth()
  const portal = PORTAL[role] || PORTAL.student
  const other = role === 'teacher' ? 'student' : 'teacher'
  const isRegister = mode === 'register'
  const [form, setForm] = useState({ fullName: '', username: '', password: '', signupCode: '' })
  const [needsCode, setNeedsCode] = useState(false)
  const askCode = isRegister && portal.role === 'TEACHER'

  useEffect(() => {
    if (!askCode) return undefined
    let live = true
    api
      .authOptions()
      .then((o) => live && setNeedsCode(!!o.teacherSignupCodeRequired))
      // If the check fails, the server still asks for the code when it needs it (see the error below).
      .catch(() => {})
    return () => {
      live = false
    }
  }, [askCode])
  const [error, setError] = useState(null)
  const [submitting, setSubmitting] = useState(false)

  const set = (key) => (event) => setForm((f) => ({ ...f, [key]: event.target.value }))

  const onSubmit = async (event) => {
    event.preventDefault()
    setSubmitting(true)
    setError(null)
    try {
      if (isRegister) await register(form.fullName, form.username, form.password, portal.role, askCode ? form.signupCode : undefined)
      else await login(form.username, form.password, portal.role)
      navigate('/')
    } catch (err) {
      setError(err)
    } finally {
      setSubmitting(false)
    }
  }

  const fieldErrors = error?.fieldErrors || {}
  const codeError = error?.code === 'TEACHER_SIGNUP_CODE' ? error.message : fieldErrors.teacherSignupCode
  const showCode = askCode && (needsCode || error?.code === 'TEACHER_SIGNUP_CODE')

  return (
    <div className={`auth auth-${role}`}>
      <section className="auth-panel">
        <a href="#/" className="brand">
          <span className="brand-mark" aria-hidden>
            N
          </span>
          <span className="brand-name">
            N.O.V.A.<span className="brand-accent"> LearnAI</span>
          </span>
        </a>
        <div className="auth-copy">
          <span className="auth-portal-tag">
            <Icon name={portal.icon} size={16} /> {portal.title}
          </span>
          <h1>{portal.headline}</h1>
          <p>{portal.lead}</p>
        </div>
        <ul className="auth-highlights">
          {portal.highlights.map((h) => (
            <li key={h.title}>
              <span className="auth-highlight-icon">
                <Icon name={h.icon} size={18} />
              </span>
              <div>
                <strong>{h.title}</strong>
                <p>{h.text}</p>
              </div>
            </li>
          ))}
        </ul>
      </section>

      <section className="auth-form-wrap">
        <ThemeToggle className="auth-theme-toggle" />
        <form className="auth-form" onSubmit={onSubmit} noValidate>
          <a href="#/" className="back-link">
            <Icon name="arrowLeft" size={14} /> Choose a different portal
          </a>
          <h2>{isRegister ? `Create a ${role} account` : `${role === 'teacher' ? 'Teacher' : 'Student'} sign in`}</h2>
          <p className="muted">
            {isRegister
              ? role === 'teacher'
                ? 'You get a teacher code to share with your students.'
                : 'You can join courses as soon as your account is ready.'
              : 'Welcome back.'}
          </p>

          {sessionMessage && !error && (
            <Alert tone="warning" icon="clock">
              {sessionMessage}
            </Alert>
          )}
          {error && !Object.keys(fieldErrors).length && error.code !== 'USERNAME_TAKEN' && error.code !== 'TEACHER_SIGNUP_CODE' && (
            <Alert tone="critical" icon="alert">
              {error.message}
              {error.code === 'WRONG_PORTAL' && (
                <>
                  {' '}
                  <a href={`#/${other}/login`}>Go to the {other} portal</a>
                </>
              )}
            </Alert>
          )}

          {isRegister && (
            <Field label="Full name" autoComplete="name" value={form.fullName} onChange={set('fullName')} error={fieldErrors.fullName} required />
          )}
          <Field
            label="Username"
            autoComplete="username"
            autoCapitalize="none"
            spellCheck={false}
            value={form.username}
            onChange={set('username')}
            error={fieldErrors.username || (error?.code === 'USERNAME_TAKEN' ? error.message : null)}
            required
          />
          {isRegister && <p className="field-hint">3–30 characters: letters, numbers, dots, underscores or hyphens. Each username can only be used once.</p>}
          <Field
            label="Password"
            type="password"
            autoComplete={isRegister ? 'new-password' : 'current-password'}
            value={form.password}
            onChange={set('password')}
            error={fieldErrors.password}
            required
          />
          {isRegister && <p className="field-hint">At least 8 characters, including a letter and a number.</p>}
          {showCode && (
            <>
              <Field
                label="Teacher sign-up code"
                autoComplete="off"
                autoCapitalize="characters"
                spellCheck={false}
                value={form.signupCode}
                onChange={set('signupCode')}
                error={codeError}
                required
              />
              <p className="field-hint">So only real teachers get teacher accounts. It is shown in the N.O.V.A. LearnAI window on the computer running this site.</p>
            </>
          )}

          <Button type="submit" loading={submitting} className="btn-block" iconRight="arrowRight">
            {isRegister ? 'Create account' : 'Sign in'}
          </Button>

          <p className="auth-switch">
            {isRegister ? 'Already have an account?' : 'New here?'}{' '}
            <a href={`#/${role}/${isRegister ? 'login' : 'register'}`}>{isRegister ? 'Sign in' : 'Create an account'}</a>
          </p>
        </form>
      </section>
    </div>
  )
}
