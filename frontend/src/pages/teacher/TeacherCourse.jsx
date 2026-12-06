import { useState } from 'react'
import { api } from '../../lib/api'
import { navigate } from '../../lib/router'
import { useAsync } from '../../lib/useAsync'
import { plural } from '../../lib/format'
import Icon from '../../components/Icon'
import { Alert, Badge, Button, Card, ConfirmButton, CopyCode, ErrorState, LinkButton, PageHeader, PageSkeleton } from '../../components/ui'
import { CourseForm } from './TeacherHome'

export default function TeacherCourse({ courseId }) {
  const { data: c, error, loading, reload, setData } = useAsync(() => api.teacher.course(courseId), [courseId])
  const [editing, setEditing] = useState(false)
  const [busy, setBusy] = useState(null)
  const [actionError, setActionError] = useState(null)

  if (loading && !c) return <PageSkeleton />
  if (error)
    return (
      <div className="page">
        <PageHeader back={{ href: '#/', label: 'My courses' }} title="Course" />
        <ErrorState error={error} onRetry={reload} />
      </div>
    )

  const run = async (name, fn) => {
    setBusy(name)
    setActionError(null)
    try {
      await fn()
    } catch (err) {
      setActionError(err)
    } finally {
      setBusy(null)
    }
  }

  const togglePublish = () =>
    run('publish', async () => setData(c.published ? await api.teacher.unpublish(c.id) : await api.teacher.publish(c.id)))
  const remove = () =>
    run('delete', async () => {
      await api.teacher.deleteCourse(c.id)
      navigate('/')
    })

  return (
    <div className="page">
      <PageHeader
        back={{ href: '#/', label: 'My courses' }}
        eyebrow={`${c.subjectCode} · ${plural(c.studentCount, 'student')}`}
        title={c.title}
        description={c.description}
        actions={
          <>
            <LinkButton href={`#/teacher/courses/${c.id}/students`} variant="secondary" icon="users">
              Students &amp; marks
            </LinkButton>
            <Button variant="secondary" icon="edit" onClick={() => setEditing((e) => !e)}>
              Edit
            </Button>
          </>
        }
      />

      {actionError && <Alert tone="critical" icon="alert">{actionError.message}</Alert>}

      {editing && (
        <Card title="Edit course" className="mb-6">
          <CourseForm
            initial={{ subjectCode: c.subjectCode, title: c.title, description: c.description || '' }}
            submitLabel="Save changes"
            onCancel={() => setEditing(false)}
            onSubmit={async (body) => {
              setData(await api.teacher.updateCourse(c.id, body))
              setEditing(false)
            }}
          />
          {c.studentCount > 0 && <p className="muted small mt-2">The subject code can’t change once students have joined.</p>}
        </Card>
      )}

      <div className="grid grid-2">
        <Card
          title={c.published ? 'Open to students' : 'Not published yet'}
          subtitle={c.published ? 'Students enter your teacher code and choose this course.' : 'Students can join once you publish.'}
          action={
            c.published ? (
              <Badge tone="good" icon="checkCircle">
                Published
              </Badge>
            ) : (
              <Badge tone="neutral" icon="eyeOff">
                Draft
              </Badge>
            )
          }
        >
          <div className="share-codes">
            <div>
              <span className="field-label">Teacher code</span>
              <CopyCode value={c.teacherCode} />
            </div>
            <div>
              <span className="field-label">Subject code</span>
              <CopyCode value={c.subjectCode} />
            </div>
          </div>
          {!c.published && c.publishCheck.issues.length > 0 && (
            <ul className="checklist mt-4">
              {c.publishCheck.issues.map((issue) => (
                <li key={issue}>
                  <Icon name="alert" size={15} /> {issue}
                </li>
              ))}
            </ul>
          )}
          <div className="form-actions mt-4">
            <Button
              variant={c.published ? 'secondary' : 'primary'}
              icon={c.published ? 'eyeOff' : 'checkCircle'}
              onClick={togglePublish}
              loading={busy === 'publish'}
              disabled={!c.published && !c.publishCheck.canPublish}
            >
              {c.published ? 'Unpublish' : 'Publish course'}
            </Button>
            {c.studentCount === 0 && (
              <ConfirmButton icon="trash" confirmLabel="Delete course and all material" onConfirm={remove} loading={busy === 'delete'}>
                Delete course
              </ConfirmButton>
            )}
          </div>
        </Card>

        <Card title="How students move through it">
          <ol className="explain-steps">
            <li>
              <strong>Module 1</strong> is the same for everyone. Its published quizzes place each student.
            </li>
            <li>
              <strong>Top</strong> 80%+, <strong>Average</strong> 50–79.99%, <strong>Slow</strong> below 50% of all answers so far.
            </li>
            <li>
              <strong>Modules 2–5</strong>: the AI rewrites your material for each student’s level and weak topics, and adds special
              quizzes. Your checkpoint quizzes are shared by everyone.
            </li>
            <li>A module opens when the previous one’s quizzes are all done.</li>
          </ol>
        </Card>
      </div>

      <h2 className="section-title mt-8">Modules</h2>
      <ol className="module-list">
        {c.modules.map((m) => (
          <li key={m.id}>
            <a className="module-card" href={`#/teacher/modules/${m.id}`}>
              <span className="module-number">{m.position}</span>
              <div className="module-body">
                <div className="module-title-row">
                  <h3>{m.title}</h3>
                  {m.materialCount === 0 ? (
                    <Badge tone="warning" icon="alert">
                      No material
                    </Badge>
                  ) : (
                    <Badge tone="good" icon="checkCircle">
                      {plural(m.materialCount, 'item')}
                    </Badge>
                  )}
                </div>
                {m.summary && <p className="muted">{m.summary}</p>}
                <div className="module-meta">
                  <span>{m.position === 1 ? 'Placement quizzes' : 'Checkpoint quizzes'}: {m.publishedQuizzes} published</span>
                  {m.draftQuizzes > 0 && <span>{plural(m.draftQuizzes, 'draft')} to review</span>}
                  {m.position > 1 && <span>Personalised per student by AI</span>}
                </div>
              </div>
              <Icon name="arrowRight" size={18} className="module-arrow" />
            </a>
          </li>
        ))}
      </ol>
    </div>
  )
}
