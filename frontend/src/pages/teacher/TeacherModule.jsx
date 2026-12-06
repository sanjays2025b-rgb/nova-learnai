import { useEffect, useRef, useState } from 'react'
import { api } from '../../lib/api'
import { navigate } from '../../lib/router'
import { useAsync } from '../../lib/useAsync'
import { dateTime, fileSize, plural } from '../../lib/format'
import Icon from '../../components/Icon'
import Markdown from '../../components/Markdown'
import { Alert, Badge, Button, Card, ConfirmButton, EmptyState, ErrorState, PageHeader, PageSkeleton, TextField } from '../../components/ui'

const MAX_UPLOAD = 20 * 1024 * 1024
const ACCEPT = '.pdf,.docx,.pptx,.txt,.md'
const POLL_MS = 3000

function ModuleInfoForm({ module: m, onSaved, onCancel }) {
  const [form, setForm] = useState({ title: m.title, summary: m.summary || '' })
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)
  const fe = error?.fieldErrors || {}
  const save = async (e) => {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      onSaved(await api.teacher.updateModule(m.id, form))
    } catch (err) {
      setError(err)
      setBusy(false)
    }
  }
  return (
    <form className="form-grid" onSubmit={save} noValidate>
      <TextField label="Module title" value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} error={fe.title} />
      <TextField label="Short summary" value={form.summary} onChange={(e) => setForm({ ...form, summary: e.target.value })} error={fe.summary} />
      {error && !Object.keys(fe).length && (
        <div className="form-span">
          <Alert tone="critical" icon="alert">{error.message}</Alert>
        </div>
      )}
      <div className="form-span form-actions">
        <Button type="submit" loading={busy} icon="check">
          Save
        </Button>
        <Button type="button" variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </form>
  )
}

function NoteEditor({ initial, onSave, onCancel, saveLabel = 'Save note' }) {
  const [form, setForm] = useState(initial || { title: '', content: '' })
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)
  const fe = error?.fieldErrors || {}
  const save = async (e) => {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await onSave(form)
    } catch (err) {
      setError(err)
      setBusy(false)
    }
  }
  return (
    <form onSubmit={save} noValidate className="stack">
      <TextField label="Title" value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} error={fe.title} />
      <TextField
        as="textarea"
        rows={10}
        label="Content"
        value={form.content}
        onChange={(e) => setForm({ ...form, content: e.target.value })}
        error={fe.content}
        hint="Plain text or simple Markdown: # headings, - lists, **bold**, `code`."
      />
      {error && !Object.keys(fe).length && <Alert tone="critical" icon="alert">{error.message}</Alert>}
      <div className="form-actions">
        <Button type="submit" loading={busy} icon="check">
          {saveLabel}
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

function UploadForm({ moduleId, onUploaded }) {
  const input = useRef(null)
  const [file, setFile] = useState(null)
  const [title, setTitle] = useState('')
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  const pick = (e) => {
    const f = e.target.files?.[0] || null
    setError(null)
    if (f && f.size > MAX_UPLOAD) {
      setError({ message: `${f.name} is ${fileSize(f.size)}. The maximum is 20 MB.` })
      setFile(null)
      return
    }
    setFile(f)
  }

  const upload = async (e) => {
    e.preventDefault()
    if (!file) return
    setBusy(true)
    setError(null)
    try {
      const material = await api.teacher.uploadFile(moduleId, file, title.trim() || undefined)
      setFile(null)
      setTitle('')
      if (input.current) input.current.value = ''
      onUploaded(material)
    } catch (err) {
      setError(err)
      if (err.code === 'UNSUPPORTED_FILE' || err.code === 'UNREADABLE_FILE' || err.code === 'FILE_TOO_LARGE') {
        setFile(null)
        if (input.current) input.current.value = ''
      }
    } finally {
      setBusy(false)
    }
  }

  return (
    <form onSubmit={upload} className="stack" noValidate>
      <label className={`dropzone ${file ? 'dropzone-ready' : ''}`}>
        <Icon name="upload" size={22} />
        <span>
          {file ? (
            <>
              <strong>{file.name}</strong> · {fileSize(file.size)}
            </>
          ) : (
            <>
              <strong>Choose a file</strong> — PDF, Word (.docx), PowerPoint (.pptx), .txt or .md, up to 20 MB
            </>
          )}
        </span>
        <input ref={input} type="file" accept={ACCEPT} onChange={pick} className="sr-only" />
      </label>
      <TextField label="Title (optional)" placeholder="Defaults to the file name" value={title} onChange={(e) => setTitle(e.target.value)} />
      {error && <Alert tone="critical" icon="alert">{error.message}</Alert>}
      <div className="form-actions">
        <Button type="submit" icon="upload" loading={busy} disabled={!file}>
          Upload
        </Button>
        <span className="muted small">The text is extracted so the AI can use it. Scanned PDFs without a text layer can’t be read.</span>
      </div>
    </form>
  )
}

function MaterialRow({ material, onChanged, onDeleted }) {
  const [mode, setMode] = useState(null) // 'view' | 'edit' | 'rename'
  const [title, setTitle] = useState(material.title)
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)
  const isFile = material.kind === 'FILE'

  const act = async (fn) => {
    setBusy(true)
    setError(null)
    try {
      await fn()
    } catch (err) {
      setError(err)
    } finally {
      setBusy(false)
    }
  }

  return (
    <li className="material">
      <div className="material-head">
        <span className="material-icon" aria-hidden>
          <Icon name={isFile ? 'file' : 'book'} size={18} />
        </span>
        <div className="material-meta">
          <strong>{material.title}</strong>
          <span className="muted small">
            {isFile ? `${material.fileName} · ${fileSize(material.fileSize)}` : 'Typed note'} · updated {dateTime(material.updatedAt)}
          </span>
          {material.textChars === 0 ? (
            <span className="text-critical small">
              <Icon name="alert" size={13} /> No readable text — the AI can’t use this file.
            </span>
          ) : (
            <span className="muted small">{material.textChars.toLocaleString()} characters the AI can read</span>
          )}
        </div>
        <div className="material-actions">
          <Button variant="ghost" size="sm" icon={mode === 'view' ? 'eyeOff' : 'eye'} onClick={() => setMode(mode === 'view' ? null : 'view')}>
            {mode === 'view' ? 'Hide' : 'View'}
          </Button>
          {isFile ? (
            <>
              <Button variant="ghost" size="sm" icon="edit" onClick={() => setMode(mode === 'rename' ? null : 'rename')}>
                Rename
              </Button>
              <Button
                variant="ghost"
                size="sm"
                icon="download"
                loading={busy && mode === null}
                onClick={() => act(() => api.teacher.downloadMaterial(material.id, material.fileName))}
              >
                Download
              </Button>
            </>
          ) : (
            <Button variant="ghost" size="sm" icon="edit" onClick={() => setMode(mode === 'edit' ? null : 'edit')}>
              Edit
            </Button>
          )}
          <ConfirmButton icon="trash" confirmLabel="Delete" onConfirm={() => act(async () => onDeleted(await api.teacher.deleteMaterial(material.id)))}>
            Delete
          </ConfirmButton>
        </div>
      </div>
      {error && <Alert tone="critical" icon="alert">{error.message}</Alert>}
      {mode === 'view' && (
        <div className="material-body">
          {isFile ? <pre className="material-text">{material.content || '(no text)'}</pre> : <Markdown text={material.content} />}
          {material.contentTruncated && <p className="muted small">Preview only. Download the file to see all of it.</p>}
        </div>
      )}
      {mode === 'edit' && (
        <div className="material-body">
          <NoteEditor
            initial={{ title: material.title, content: material.content }}
            onCancel={() => setMode(null)}
            onSave={async (form) => {
              onChanged(await api.teacher.updateNote(material.id, form))
              setMode(null)
            }}
          />
        </div>
      )}
      {mode === 'rename' && (
        <form
          className="material-body inline-form"
          onSubmit={(e) => {
            e.preventDefault()
            act(async () => {
              onChanged(await api.teacher.renameMaterial(material.id, title.trim()))
              setMode(null)
            })
          }}
        >
          <TextField label="Title" value={title} onChange={(e) => setTitle(e.target.value)} />
          <Button type="submit" size="sm" loading={busy} icon="check">
            Save
          </Button>
        </form>
      )}
    </li>
  )
}

function GenerateForm({ module: m, onStarted }) {
  const [form, setForm] = useState({ title: '', questionCount: 5, instructions: '' })
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)
  const fe = error?.fieldErrors || {}
  const blocked = !m.aiAvailable || m.aiReadableChars === 0

  const submit = async (e) => {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      const quiz = await api.teacher.generateQuiz(m.id, {
        title: form.title.trim() || null,
        questionCount: Number(form.questionCount),
        instructions: form.instructions.trim() || null,
      })
      setForm({ title: '', questionCount: 5, instructions: '' })
      onStarted(quiz)
    } catch (err) {
      setError(err)
    } finally {
      setBusy(false)
    }
  }

  return (
    <form onSubmit={submit} className="stack" noValidate>
      {!m.aiAvailable && (
        <Alert tone="warning" icon="alert" title="The AI model is offline">
          {m.aiDetail || 'Start Ollama to draft quizzes.'} You can still write quizzes yourself.
        </Alert>
      )}
      {m.aiAvailable && m.aiReadableChars === 0 && (
        <Alert tone="info" icon="bulb">
          Add a note or a file with readable text first. The AI only writes questions from your material.
        </Alert>
      )}
      <div className="form-grid">
        <TextField label="Quiz title (optional)" value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} error={fe.title} />
        <TextField
          label="Number of questions"
          type="number"
          min={3}
          max={15}
          value={form.questionCount}
          onChange={(e) => setForm({ ...form, questionCount: e.target.value })}
          error={fe.questionCount}
        />
        <TextField
          as="textarea"
          rows={2}
          className="form-span"
          label="Instructions for the AI (optional)"
          placeholder="e.g. Focus on the light reactions; include one question on chlorophyll."
          value={form.instructions}
          onChange={(e) => setForm({ ...form, instructions: e.target.value })}
          error={fe.instructions}
        />
      </div>
      {error && !Object.keys(fe).length && <Alert tone="critical" icon="alert">{error.message}</Alert>}
      <div className="form-actions">
        <Button type="submit" icon="sparkles" loading={busy} disabled={blocked}>
          Draft with AI
        </Button>
        <span className="muted small">The draft is not visible to students until you review and publish it.</span>
      </div>
    </form>
  )
}

function QuizRow({ quiz }) {
  const generating = quiz.generation === 'GENERATING'
  return (
    <li>
      <a href={`#/teacher/quizzes/${quiz.id}`} className="quiz-row">
        <span className="quiz-row-main">
          <strong>{quiz.title}</strong>
          <span className="muted small">
            {generating ? 'AI is drafting questions…' : plural(quiz.questionCount, 'question')}
            {quiz.attemptCount > 0 && ` · ${plural(quiz.attemptCount, 'submission')}`}
          </span>
          {quiz.generation === 'FAILED' && <span className="text-critical small">{quiz.generationError}</span>}
        </span>
        <span className="quiz-row-badges">
          {quiz.origin === 'AI' && (
            <Badge tone="info" icon="sparkles">
              AI draft
            </Badge>
          )}
          {generating ? (
            <span className="spinner spinner-sm" aria-label="Drafting" />
          ) : quiz.generation === 'FAILED' ? (
            <Badge tone="critical" icon="alert">
              Failed
            </Badge>
          ) : quiz.status === 'PUBLISHED' ? (
            <Badge tone="good" icon="checkCircle">
              Published
            </Badge>
          ) : (
            <Badge tone="warning" icon="edit">
              Draft — review
            </Badge>
          )}
          <Icon name="arrowRight" size={16} className="muted" />
        </span>
      </a>
    </li>
  )
}

export default function TeacherModule({ moduleId }) {
  const { data: m, error, loading, reload, setData } = useAsync(() => api.teacher.module(moduleId), [moduleId])
  const [editingInfo, setEditingInfo] = useState(false)
  const [adding, setAdding] = useState('note')
  const [creating, setCreating] = useState(false)
  const [createError, setCreateError] = useState(null)
  const generating = m?.quizzes.some((q) => q.generation === 'GENERATING')

  useEffect(() => {
    if (!generating) return undefined
    const timer = setTimeout(() => {
      api.teacher.module(moduleId).then(setData, () => {})
    }, POLL_MS)
    return () => clearTimeout(timer)
  }, [generating, m, moduleId, setData])

  if (loading && !m) return <PageSkeleton />
  if (error)
    return (
      <div className="page">
        <PageHeader back={{ href: '#/', label: 'My courses' }} title="Module" />
        <ErrorState error={error} onRetry={reload} />
      </div>
    )

  const refresh = () => api.teacher.module(moduleId).then(setData, () => {})
  const kindLabel = m.position === 1 ? 'placement' : 'checkpoint'

  const createBlank = async () => {
    setCreating(true)
    setCreateError(null)
    try {
      const quiz = await api.teacher.createQuiz(m.id, `Module ${m.position} ${kindLabel} quiz ${m.quizzes.length + 1}`)
      navigate(`/teacher/quizzes/${quiz.id}`)
    } catch (err) {
      setCreateError(err)
      setCreating(false)
    }
  }

  return (
    <div className="page">
      <PageHeader
        back={{ href: `#/teacher/courses/${m.courseId}`, label: `${m.subjectCode} · ${m.courseTitle}` }}
        eyebrow={`Module ${m.position} of 5`}
        title={m.title}
        description={m.summary}
        actions={
          !editingInfo && (
            <Button variant="secondary" icon="edit" onClick={() => setEditingInfo(true)}>
              Rename
            </Button>
          )
        }
      />

      {editingInfo && (
        <Card className="mb-6">
          <ModuleInfoForm
            module={m}
            onCancel={() => setEditingInfo(false)}
            onSaved={() => {
              setEditingInfo(false)
              refresh()
            }}
          />
        </Card>
      )}

      <Alert tone="info" icon={m.position === 1 ? 'target' : 'sparkles'}>
        {m.position === 1
          ? 'Module 1 is the same for every student. Its published quizzes decide whether each student is Top, Average or Slow.'
          : 'Each student sees an AI-rewritten version of this material for their level, plus special quizzes built from it. Your checkpoint quizzes are shared by everyone. Changing the material refreshes students’ notes.'}
      </Alert>

      <div className="grid grid-module mt-6">
        <div className="lesson-column">
          <Card title="Base material" subtitle={`${plural(m.materials.length, 'item')} · ${m.aiReadableChars.toLocaleString()} characters available to the AI`}>
            {m.materials.length === 0 ? (
              <EmptyState icon="book" title="No material yet">
                Write a note or upload your PDF, Word or PowerPoint files below.
              </EmptyState>
            ) : (
              <ul className="material-list">
                {m.materials.map((mat) => (
                  <MaterialRow
                    key={mat.id}
                    material={mat}
                    onChanged={(updated) => setData({ ...m, materials: m.materials.map((x) => (x.id === updated.id ? updated : x)) })}
                    onDeleted={refresh}
                  />
                ))}
              </ul>
            )}
          </Card>

          <Card
            title="Add material"
            className="mt-4"
            action={
              <div className="segmented" role="tablist">
                <button type="button" role="tab" aria-selected={adding === 'note'} className={adding === 'note' ? 'active' : ''} onClick={() => setAdding('note')}>
                  <Icon name="edit" size={14} /> Write a note
                </button>
                <button type="button" role="tab" aria-selected={adding === 'file'} className={adding === 'file' ? 'active' : ''} onClick={() => setAdding('file')}>
                  <Icon name="upload" size={14} /> Upload a file
                </button>
              </div>
            }
          >
            {adding === 'note' ? (
              <NoteEditor
                key={m.materials.length}
                saveLabel="Add note"
                onSave={async (form) => {
                  await api.teacher.addNote(m.id, form)
                  await refresh()
                }}
              />
            ) : (
              <UploadForm moduleId={m.id} onUploaded={refresh} />
            )}
          </Card>
        </div>

        <div className="side-column">
          <Card
            title={m.position === 1 ? 'Placement quizzes' : 'Checkpoint quizzes'}
            subtitle={m.position === 1 ? 'Every student takes these first' : 'Shared by all students in this module'}
            action={
              <Button size="sm" variant="secondary" icon="plus" onClick={createBlank} loading={creating}>
                Write one
              </Button>
            }
          >
            {createError && <Alert tone="critical" icon="alert">{createError.message}</Alert>}
            {m.quizzes.length === 0 ? (
              <EmptyState icon="file" title={m.position === 1 ? 'No placement quizzes yet' : 'No checkpoint quizzes yet'}>
                Draft one with AI below, or write it yourself.
              </EmptyState>
            ) : (
              <ul className="quiz-rows">
                {m.quizzes.map((q) => (
                  <QuizRow key={q.id} quiz={q} />
                ))}
              </ul>
            )}
          </Card>

          <Card title="Draft a quiz with AI" subtitle="Questions come only from this module’s material" className="mt-4">
            <GenerateForm module={m} onStarted={(quiz) => setData({ ...m, quizzes: [...m.quizzes, quiz] })} />
          </Card>
        </div>
      </div>
    </div>
  )
}
