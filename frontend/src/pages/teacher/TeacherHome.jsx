import { useState } from 'react'
import { useAuth } from '../../context/AuthContext'
import { api } from '../../lib/api'
import { navigate } from '../../lib/router'
import { useAsync } from '../../lib/useAsync'
import { plural } from '../../lib/format'
import Icon from '../../components/Icon'
import { Alert, Badge, Button, Card, CopyCode, EmptyState, ErrorState, PageHeader, PageSkeleton, TextField } from '../../components/ui'

export function CourseForm({ initial, submitLabel, onSubmit, onCancel }) {
  const [form, setForm] = useState(initial || { subjectCode: '', title: '', description: '' })
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)
  const set = (key) => (e) => setForm((f) => ({ ...f, [key]: key === 'subjectCode' ? e.target.value.toUpperCase() : e.target.value }))
  const fe = error?.fieldErrors || {}

  const submit = async (e) => {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await onSubmit({ ...form, subjectCode: form.subjectCode.trim(), title: form.title.trim() })
    } catch (err) {
      setError(err)
      setBusy(false)
    }
  }

  return (
    <form className="form-grid" onSubmit={submit} noValidate>
      <TextField
        label="Subject code"
        placeholder="BIO101"
        value={form.subjectCode}
        onChange={set('subjectCode')}
        error={fe.subjectCode || (error?.code === 'SUBJECT_CODE_TAKEN' ? error.message : null)}
        hint="Students see this code and the title when they choose your course."
        autoComplete="off"
      />
      <TextField label="Course title" placeholder="Biology: Energy in Life" value={form.title} onChange={set('title')} error={fe.title} />
      <TextField
        as="textarea"
        rows={3}
        label="Description (optional)"
        value={form.description || ''}
        onChange={set('description')}
        error={fe.description}
        className="form-span"
      />
      {error && !Object.keys(fe).length && error.code !== 'SUBJECT_CODE_TAKEN' && (
        <div className="form-span">
          <Alert tone="critical" icon="alert">{error.message}</Alert>
        </div>
      )}
      <div className="form-span form-actions">
        <Button type="submit" loading={busy} icon="check">
          {submitLabel}
        </Button>
        {onCancel && (
          <Button type="button" variant="ghost" onClick={onCancel}>
            Cancel
          </Button>
        )}
      </div>
    </form>
  )
}

export default function TeacherHome() {
  const { user } = useAuth()
  const { data: courses, error, loading, reload } = useAsync(() => api.teacher.courses(), [])
  const [creating, setCreating] = useState(false)

  if (loading && !courses) return <PageSkeleton />
  if (error) return <ErrorState error={error} onRetry={reload} />
  const firstName = (user?.fullName || '').split(' ')[0]
  const showForm = creating || courses.length === 0

  const create = async (body) => {
    const course = await api.teacher.createCourse(body)
    navigate(`/teacher/courses/${course.id}`)
  }

  return (
    <div className="page">
      <PageHeader
        eyebrow="Teacher portal"
        title={`Welcome, ${firstName}`}
        description="Your courses, their material, and your students’ marks."
        actions={
          !showForm && (
            <Button icon="plus" onClick={() => setCreating(true)}>
              New course
            </Button>
          )
        }
      />

      <div className="teacher-code-hero card card-padded">
        <div>
          <p className="eyebrow">Your teacher code</p>
          <CopyCode value={user.teacherCode} />
        </div>
        <p className="muted">
          Students enter <strong>your teacher code</strong> and pick the course from a list of your <strong>published</strong> courses.
        </p>
      </div>

      {showForm && (
        <Card title="Create a course" subtitle="Five modules are created for you. Module 1 places your students." className="mt-6">
          <CourseForm submitLabel="Create course" onSubmit={create} onCancel={courses.length ? () => setCreating(false) : null} />
        </Card>
      )}

      {courses.length > 0 && (
        <>
          <h2 className="section-title mt-8">Your courses</h2>
          <div className="grid grid-3">
            {courses.map((c) => (
              <a key={c.id} href={`#/teacher/courses/${c.id}`} className="card card-padded course-tile">
                <div className="course-card-top">
                  <span className="subject-code">{c.subjectCode}</span>
                  {c.published ? (
                    <Badge tone="good" icon="checkCircle">
                      Open to students
                    </Badge>
                  ) : (
                    <Badge tone="neutral" icon="eyeOff">
                      Draft
                    </Badge>
                  )}
                </div>
                <h2>{c.title}</h2>
                {c.description && <p className="course-card-desc">{c.description}</p>}
                <ul className="tile-facts">
                  <li>
                    <Icon name="users" size={14} /> {plural(c.studentCount, 'student')}
                  </li>
                  <li>
                    <Icon name="layers" size={14} /> {c.modulesWithMaterial}/5 modules with material
                  </li>
                  <li>
                    <Icon name="file" size={14} /> {plural(c.publishedQuizzes, 'published quiz', 'published quizzes')}
                  </li>
                </ul>
              </a>
            ))}
          </div>
        </>
      )}
      {courses.length === 0 && !showForm && <EmptyState icon="book" title="No courses yet" />}
    </div>
  )
}
