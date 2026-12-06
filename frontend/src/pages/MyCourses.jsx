import { useEffect, useState } from 'react'
import { useAuth } from '../context/AuthContext'
import { useCourses } from '../context/CourseContext'
import { api } from '../lib/api'
import { navigate } from '../lib/router'
import { TIER_META, dateTime } from '../lib/format'
import Icon from '../components/Icon'
import { Alert, Button, Card, ErrorState, PageHeader, PageSkeleton, TextField, TierBadge } from '../components/ui'

const TEACHER_CODE = /^T-[A-Z0-9]{6}$/

function JoinForm({ compact }) {
  const { join } = useCourses()
  const [teacherCode, setTeacherCode] = useState('')
  const [lookup, setLookup] = useState({ code: null, data: null, error: null, loading: false })
  const [selected, setSelected] = useState(null)
  const [joinError, setJoinError] = useState(null)
  const [busy, setBusy] = useState(false)

  const find = async (code) => {
    const clean = code.trim().toUpperCase()
    if (!clean) return
    setSelected(null)
    setJoinError(null)
    setLookup({ code: clean, data: null, error: null, loading: true })
    try {
      const data = await api.teacherCourses(clean)
      setLookup({ code: clean, data, error: null, loading: false })
      const open = data.courses.filter((c) => !c.joined)
      if (open.length === 1) setSelected(open[0].subjectCode)
    } catch (err) {
      setLookup({ code: clean, data: null, error: err, loading: false })
    }
  }

  // Look the teacher up as soon as a complete code has been typed or pasted.
  useEffect(() => {
    const clean = teacherCode.trim().toUpperCase()
    if (!TEACHER_CODE.test(clean) || clean === lookup.code) return undefined
    const timer = setTimeout(() => find(clean), 300)
    return () => clearTimeout(timer)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [teacherCode])

  const submitLookup = (e) => {
    e.preventDefault()
    find(teacherCode)
  }

  const doJoin = async () => {
    setBusy(true)
    setJoinError(null)
    try {
      const course = await join(lookup.data.teacherCode, selected)
      navigate(`/courses/${course.id}`)
    } catch (err) {
      setJoinError(err)
      setBusy(false)
    }
  }

  const data = lookup.data
  const lookupError = Object.keys(lookup.error?.fieldErrors || {}).length ? 'Enter a valid teacher code.' : lookup.error?.message

  return (
    <Card title="Join a course" subtitle="Enter your teacher’s code, then choose their course." className={compact ? '' : 'join-card'}>
      <form className="join-form join-form-lookup" onSubmit={submitLookup} noValidate>
        <TextField
          label="Teacher code"
          placeholder="T-K7P2QX"
          value={teacherCode}
          onChange={(e) => setTeacherCode(e.target.value.toUpperCase())}
          error={lookup.error && lookup.code === teacherCode.trim().toUpperCase() ? lookupError : null}
          autoComplete="off"
          spellCheck={false}
        />
        <Button type="submit" variant="secondary" icon="search" loading={lookup.loading}>
          Find courses
        </Button>
      </form>

      {data && (
        <div className="course-picker">
          <p className="course-picker-head">
            <Icon name="school" size={15} /> Courses by <strong>{data.teacherName}</strong>
          </p>
          {data.courses.length === 0 ? (
            <Alert tone="info" icon="clock">
              {data.teacherName} has no open courses yet. Ask them to publish the course, then try again.
            </Alert>
          ) : (
            <div className="course-options" role="radiogroup" aria-label="Choose a course">
              {data.courses.map((c) => (
                <label key={c.id} className={`course-option ${selected === c.subjectCode ? 'course-option-selected' : ''} ${c.joined ? 'course-option-joined' : ''}`}>
                  <input
                    type="radio"
                    name="course-choice"
                    value={c.subjectCode}
                    checked={selected === c.subjectCode}
                    disabled={c.joined}
                    onChange={() => setSelected(c.subjectCode)}
                  />
                  <span className="subject-code">{c.subjectCode}</span>
                  <span className="course-option-text">
                    <strong>{c.title}</strong>
                    {c.description && <span className="muted small">{c.description}</span>}
                  </span>
                  {c.joined && (
                    <a className="course-option-joined-link small" href={`#/courses/${c.id}`}>
                      Joined · open
                    </a>
                  )}
                </label>
              ))}
            </div>
          )}
          {joinError && <Alert tone="critical" icon="alert">{joinError.message}</Alert>}
          {data.courses.some((c) => !c.joined) && (
            <Button icon="plus" onClick={doJoin} loading={busy} disabled={!selected}>
              {selected ? `Join ${selected}` : 'Choose a course'}
            </Button>
          )}
        </div>
      )}
    </Card>
  )
}

export default function MyCourses() {
  const { user } = useAuth()
  const { courses, loading, error, reload } = useCourses()
  if (loading) return <PageSkeleton />
  if (error) return <ErrorState error={error} onRetry={reload} />
  const firstName = (user?.fullName || '').split(' ')[0]

  return (
    <div className="page">
      <PageHeader eyebrow="Student portal" title={`Hello, ${firstName}`} description="Your courses, and your level in each one." />

      {courses.length === 0 ? (
        <div className="grid grid-2">
          <JoinForm />
          <Card title="How your course adapts">
            <ol className="explain-steps">
              <li>
                <strong>Study Module 1</strong> and take its quizzes. Each quiz can be submitted once.
              </li>
              <li>
                <strong>You are placed</strong> from your combined score: Top (80% or more), Average (50–79%) or Slow (below 50%).
              </li>
              <li>
                <strong>Modules 2–5 are written for you</strong> by the AI from your teacher’s material, with special quizzes on your weak topics.
              </li>
              <li>
                <strong>Every quiz counts.</strong> Your cumulative average and level are recalculated after each one.
              </li>
            </ol>
          </Card>
        </div>
      ) : (
        <>
          <div className="grid grid-3">
            {courses.map((c) => (
              <a key={c.id} href={`#/courses/${c.id}`} className={`card card-padded course-tile ${c.open ? '' : 'course-tile-closed'}`}>
                <div className="course-card-top">
                  <span className="subject-code">{c.subjectCode}</span>
                  <TierBadge tier={c.tier} />
                </div>
                <h2>{c.title}</h2>
                <p className="muted small">
                  <Icon name="school" size={13} /> {c.teacherName}
                </p>
                {c.description && <p className="course-card-desc">{c.description}</p>}
                <p className="muted small course-tile-foot">
                  {c.open ? TIER_META[c.tier].description : 'Your teacher has closed this course for now.'}
                  <span>Joined {dateTime(c.enrolledAt)}</span>
                </p>
              </a>
            ))}
          </div>
          <div className="mt-6">
            <JoinForm compact />
          </div>
        </>
      )}
    </div>
  )
}
