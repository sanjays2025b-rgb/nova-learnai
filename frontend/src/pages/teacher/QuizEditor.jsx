import { useEffect, useState } from 'react'
import { api } from '../../lib/api'
import { navigate } from '../../lib/router'
import { useAsync } from '../../lib/useAsync'
import { KIND_LABEL, plural } from '../../lib/format'
import Icon from '../../components/Icon'
import CodeEditor from '../../components/CodeEditor'
import { TestResults } from '../../components/CodeQuestion'
import { passedCount, runPython } from '../../lib/python'
import { Alert, Badge, Button, Card, ConfirmButton, EmptyState, ErrorState, PageHeader, PageSkeleton, TextField } from '../../components/ui'

const POLL_MS = 3000
const DIFFICULTIES = ['EASY', 'MEDIUM', 'HARD']
const LETTERS = 'ABCDEF'

let localKey = 0
const withKey = (q) => ({ ...q, _key: ++localKey })

function blankQuestion(topic, kind = 'CHOICE') {
  const base = { topic: topic || '', prompt: '', explanation: '', difficulty: 'MEDIUM', kind }
  if (kind === 'CODE') {
    return withKey({
      ...base,
      options: [],
      correctIndex: 0,
      starterCode: 'def add(a, b):\n    # write your code here\n    pass',
      tests: [{ label: 'adds two numbers', code: 'assert add(2, 3) == 5' }],
    })
  }
  return withKey({ ...base, options: ['', '', '', ''], correctIndex: 0 })
}

function toForm(quiz) {
  return {
    title: quiz.title,
    questions: quiz.questions.map((q) =>
      withKey({ ...q, kind: q.kind || 'CHOICE', explanation: q.explanation || '', starterCode: q.starterCode || '', tests: q.tests || [] }),
    ),
  }
}

/** Starter code, tests, and a scratch solution to check the tests with (the solution is not saved). */
function CodeQuestionEditor({ q, index, err, locked, set }) {
  const [solution, setSolution] = useState('')
  const [check, setCheck] = useState(null)
  const [checking, setChecking] = useState(false)
  const setTest = (i, patch) => set({ tests: q.tests.map((t, j) => (j === i ? { ...t, ...patch } : t)) })
  const tryTests = async () => {
    setChecking(true)
    try {
      setCheck(await runPython(solution || q.starterCode, q.tests))
    } finally {
      setChecking(false)
    }
  }
  return (
    <div className="q-code">
      <span className="field-label">Starter code students begin with</span>
      <CodeEditor value={q.starterCode} onChange={(v) => set({ starterCode: v })} readOnly={locked} rows={6} label={`Starter code for question ${index + 1}`} />
      <span className="field-label mt-3 block">Tests: Python that must run without an error after the student's code</span>
      <p className="muted small">
        Use <code>assert</code>, e.g. <code>assert add(2, 3) == 5</code>. To check printed text, call the code and then use{' '}
        <code>output()</code> (everything printed so far), e.g. <code>greet("Bo")</code> then <code>assert "Hello, Bo!" in output()</code>.
        Students see the tests.
      </p>
      <ol className="q-tests">
        {q.tests.map((t, i) => (
          <li key={i} className="q-test">
            <input
              className="input"
              value={t.label}
              onChange={(e) => setTest(i, { label: e.target.value })}
              placeholder="What it checks, e.g. adds two numbers"
              aria-label={`Test ${i + 1} description`}
            />
            <CodeEditor value={t.code} onChange={(v) => setTest(i, { code: v })} readOnly={locked} rows={2} label={`Test ${i + 1} code`} />
            {q.tests.length > 1 && !locked && (
              <button type="button" className="icon-button" onClick={() => set({ tests: q.tests.filter((_, j) => j !== i) })} aria-label={`Remove test ${i + 1}`}>
                <Icon name="x" size={15} />
              </button>
            )}
          </li>
        ))}
      </ol>
      {err('tests') && <span className="field-error">{err('tests')}</span>}
      {!locked && q.tests.length < 20 && (
        <Button type="button" variant="ghost" size="sm" icon="plus" onClick={() => set({ tests: [...q.tests, { label: '', code: '' }] })}>
          Add test
        </Button>
      )}
      <details className="q-try mt-3">
        <summary>Try the tests with a solution (not saved)</summary>
        <CodeEditor value={solution} onChange={setSolution} rows={6} label={`Solution to try for question ${index + 1}`} />
        <div className="code-run">
          <Button type="button" variant="secondary" size="sm" icon="play" onClick={tryTests} loading={checking}>
            Run the tests
          </Button>
          {check && (
            <span className={`code-score ${passedCount(check) === q.tests.length ? 'code-score-pass' : 'code-score-fail'}`} role="status">
              {passedCount(check)} of {q.tests.length} passed
            </span>
          )}
        </div>
        {check?.error && <div className="code-error">{check.error}</div>}
        {check && <TestResults result={check} tests={q.tests} />}
      </details>
    </div>
  )
}

function QuestionEditor({ q, index, count, errors, locked, onChange, onRemove, onMove }) {
  const set = (patch) => onChange({ ...q, ...patch })
  const err = (field) => errors[`questions[${index}].${field}`]
  const setOption = (i, value) => set({ options: q.options.map((o, j) => (j === i ? value : o)) })
  const removeOption = (i) => {
    const options = q.options.filter((_, j) => j !== i)
    const correctIndex = q.correctIndex === i ? 0 : q.correctIndex > i ? q.correctIndex - 1 : q.correctIndex
    set({ options, correctIndex })
  }

  return (
    <li className="q-edit card card-padded">
      <div className="q-edit-head">
        <span className="q-edit-number">
          Question {index + 1}{' '}
          <Badge tone={q.kind === 'CODE' ? 'info' : 'neutral'}>{q.kind === 'CODE' ? 'Python coding' : 'Multiple choice'}</Badge>
        </span>
        {!locked && (
          <span className="q-edit-tools">
            <button type="button" className="icon-button" onClick={() => onMove(-1)} disabled={index === 0} aria-label="Move up" title="Move up">
              <Icon name="arrowLeft" size={16} className="rot-90" />
            </button>
            <button type="button" className="icon-button" onClick={() => onMove(1)} disabled={index === count - 1} aria-label="Move down" title="Move down">
              <Icon name="arrowRight" size={16} className="rot-90" />
            </button>
            <button type="button" className="icon-button" onClick={onRemove} aria-label="Remove question" title="Remove question">
              <Icon name="trash" size={16} />
            </button>
          </span>
        )}
      </div>
      <fieldset disabled={locked} className="q-edit-body">
        <TextField as="textarea" rows={2} label="Question" value={q.prompt} onChange={(e) => set({ prompt: e.target.value })} error={err('prompt')} />
        {q.kind === 'CODE' ? (
          <CodeQuestionEditor q={q} index={index} err={err} locked={locked} set={set} />
        ) : (
        <div className="q-options" role="radiogroup" aria-label={`Correct answer for question ${index + 1}`}>
          <span className="field-label">Options — select the correct one</span>
          {q.options.map((opt, i) => (
            <div key={i} className={`q-option ${q.correctIndex === i ? 'q-option-correct' : ''}`}>
              <label className="q-option-radio" title="Correct answer">
                <input type="radio" name={`correct-${q._key}`} checked={q.correctIndex === i} onChange={() => set({ correctIndex: i })} />
                <span>{LETTERS[i]}</span>
              </label>
              <input
                className="input"
                value={opt}
                onChange={(e) => setOption(i, e.target.value)}
                placeholder={`Option ${LETTERS[i]}`}
                aria-label={`Option ${LETTERS[i]}`}
              />
              {q.options.length > 2 && !locked && (
                <button type="button" className="icon-button" onClick={() => removeOption(i)} aria-label={`Remove option ${LETTERS[i]}`}>
                  <Icon name="x" size={15} />
                </button>
              )}
            </div>
          ))}
          {err('options') && <span className="field-error">{err('options')}</span>}
          {q.options.length < 6 && !locked && (
            <Button type="button" variant="ghost" size="sm" icon="plus" onClick={() => set({ options: [...q.options, ''] })}>
              Add option
            </Button>
          )}
        </div>
        )}
        <div className="form-grid">
          <TextField label="Topic" value={q.topic} onChange={(e) => set({ topic: e.target.value })} error={err('topic')} hint="Used for weak-topic tracking." />
          <label className="field">
            <span className="field-label">Difficulty</span>
            <select className="input" value={q.difficulty} onChange={(e) => set({ difficulty: e.target.value })}>
              {DIFFICULTIES.map((d) => (
                <option key={d} value={d}>
                  {d.charAt(0) + d.slice(1).toLowerCase()}
                </option>
              ))}
            </select>
          </label>
          <TextField
            as="textarea"
            rows={2}
            className="form-span"
            label="Explanation shown after submission"
            value={q.explanation}
            onChange={(e) => set({ explanation: e.target.value })}
            error={err('explanation')}
          />
        </div>
      </fieldset>
    </li>
  )
}

export default function QuizEditor({ quizId }) {
  const { data: quiz, error, loading, reload, setData } = useAsync(() => api.teacher.quiz(quizId), [quizId])
  const [form, setForm] = useState(null)
  const [formSource, setFormSource] = useState(null)
  const [dirty, setDirty] = useState(false)
  const [busy, setBusy] = useState(null)
  const [saveError, setSaveError] = useState(null)
  const [notice, setNotice] = useState(null)
  const generating = quiz?.generation === 'GENERATING'

  // Re-derive the editable copy whenever fresh server data arrives and there are no unsaved edits.
  if (quiz && !dirty && quiz !== formSource) {
    setFormSource(quiz)
    setForm(toForm(quiz))
  }

  useEffect(() => {
    if (!generating) return undefined
    const timer = setTimeout(() => api.teacher.quiz(quizId).then(setData, () => {}), POLL_MS)
    return () => clearTimeout(timer)
  }, [generating, quiz, quizId, setData])

  if (loading && !quiz) return <PageSkeleton />
  if (error)
    return (
      <div className="page">
        <PageHeader back={{ href: '#/', label: 'My courses' }} title="Quiz" />
        <ErrorState error={error} onRetry={reload} />
      </div>
    )
  if (!form) return <PageSkeleton />

  const locked = quiz.locked
  const published = quiz.status === 'PUBLISHED'
  const fieldErrors = saveError?.fieldErrors || {}
  const back = { href: `#/teacher/modules/${quiz.moduleId}`, label: `Module ${quiz.modulePosition}: ${quiz.moduleTitle}` }

  const update = (next) => {
    setForm(next)
    setDirty(true)
    setNotice(null)
  }
  const setQuestion = (i, q) => update({ ...form, questions: form.questions.map((x, j) => (j === i ? q : x)) })
  const move = (i, delta) => {
    const qs = [...form.questions]
    const [item] = qs.splice(i, 1)
    qs.splice(i + delta, 0, item)
    update({ ...form, questions: qs })
  }

  const run = async (name, fn) => {
    setBusy(name)
    setSaveError(null)
    setNotice(null)
    try {
      await fn()
    } catch (err) {
      setSaveError(err)
    } finally {
      setBusy(null)
    }
  }

  const save = () =>
    run('save', async () => {
      const body = {
        title: form.title.trim(),
        questions: form.questions.map((q) =>
          q.kind === 'CODE'
            ? {
                kind: 'CODE',
                topic: (q.topic || '').trim(),
                prompt: q.prompt.trim(),
                explanation: q.explanation.trim() || null,
                difficulty: q.difficulty,
                starterCode: q.starterCode,
                tests: q.tests.map((t) => ({ label: t.label.trim(), code: t.code })),
              }
            : {
                kind: 'CHOICE',
                topic: (q.topic || '').trim(),
                prompt: q.prompt.trim(),
                options: q.options.map((o) => o.trim()),
                correctIndex: q.correctIndex,
                explanation: q.explanation.trim() || null,
                difficulty: q.difficulty,
              },
        ),
      }
      const saved = await api.teacher.updateQuiz(quiz.id, body)
      setDirty(false)
      setData(saved)
      setNotice('Saved.')
    })
  const publish = () =>
    run('publish', async () => {
      setData(await api.teacher.publishQuiz(quiz.id))
      setNotice('Published. Students can take it now.')
    })
  const unpublish = () => run('publish', async () => setData(await api.teacher.unpublishQuiz(quiz.id)))
  const remove = () =>
    run('delete', async () => {
      await api.teacher.deleteQuiz(quiz.id)
      navigate(`/teacher/modules/${quiz.moduleId}`)
    })

  return (
    <div className="page page-narrow-wide">
      <PageHeader
        back={back}
        eyebrow={`${KIND_LABEL[quiz.kind]} · ${plural(form.questions.length, 'question')}`}
        title={quiz.title}
        actions={
          <span className="quiz-row-badges">
            {quiz.origin === 'AI' && (
              <Badge tone="info" icon="sparkles">
                Drafted by AI
              </Badge>
            )}
            {published ? (
              <Badge tone="good" icon="checkCircle">
                Published
              </Badge>
            ) : (
              <Badge tone="warning" icon="edit">
                Draft
              </Badge>
            )}
          </span>
        }
      />

      {generating && (
        <Card className="pers-card pers-working">
          <div className="pers-working-inner">
            <span className="spinner" aria-hidden />
            <div>
              <h2>The AI is drafting questions from your material</h2>
              <p className="muted">This page updates by itself. You can leave and come back.</p>
            </div>
          </div>
        </Card>
      )}
      {quiz.generation === 'FAILED' && (
        <Alert tone="critical" icon="alert" title="The AI couldn’t draft this quiz">
          {quiz.generationError} You can write the questions yourself below, or delete this quiz and try again.
        </Alert>
      )}
      {locked && (
        <Alert tone="info" icon="lock" title={`${plural(quiz.attemptCount, 'student has', 'students have')} submitted this quiz`}>
          It can no longer be edited or unpublished, so everyone’s marks stay comparable.
        </Alert>
      )}
      {quiz.origin === 'AI' && !published && !generating && quiz.generation !== 'FAILED' && (
        <Alert tone="warning" icon="eye" title="Review before publishing">
          Check every question and correct answer against your material. Students only see this quiz after you publish it.
        </Alert>
      )}

      {!generating && (
        <>
          <Card className="mt-4">
            <TextField
              label="Quiz title"
              value={form.title}
              onChange={(e) => update({ ...form, title: e.target.value })}
              error={fieldErrors.title}
              disabled={locked}
            />
          </Card>

          {form.questions.length === 0 ? (
            <EmptyState icon="file" title="No questions yet">
              Add questions below. A quiz needs at least one question to be published.
            </EmptyState>
          ) : (
            <ol className="q-edit-list">
              {form.questions.map((q, i) => (
                <QuestionEditor
                  key={q._key}
                  q={q}
                  index={i}
                  count={form.questions.length}
                  errors={fieldErrors}
                  locked={locked}
                  onChange={(next) => setQuestion(i, next)}
                  onRemove={() => update({ ...form, questions: form.questions.filter((_, j) => j !== i) })}
                  onMove={(delta) => move(i, delta)}
                />
              ))}
            </ol>
          )}

          {!locked && (
            <div className="add-question mt-4">
              <Button
                variant="secondary"
                icon="plus"
                onClick={() => update({ ...form, questions: [...form.questions, blankQuestion(form.questions.at(-1)?.topic)] })}
              >
                Add multiple-choice question
              </Button>
              <Button
                variant="secondary"
                icon="play"
                onClick={() => update({ ...form, questions: [...form.questions, blankQuestion(form.questions.at(-1)?.topic, 'CODE')] })}
              >
                Add Python coding question
              </Button>
            </div>
          )}

          <div className="sticky-actions">
            {saveError && (
              <Alert tone="critical" icon="alert">
                {Object.keys(fieldErrors).length ? 'Some fields need attention — see the highlighted questions.' : saveError.message}
              </Alert>
            )}
            {notice && (
              <Alert tone="info" icon="checkCircle">
                {notice}
              </Alert>
            )}
            <div className="form-actions">
              {!locked && (
                <Button icon="check" onClick={save} loading={busy === 'save'} disabled={!dirty}>
                  Save changes
                </Button>
              )}
              {!locked &&
                (published ? (
                  <Button variant="secondary" icon="eyeOff" onClick={unpublish} loading={busy === 'publish'}>
                    Unpublish
                  </Button>
                ) : (
                  <Button variant="secondary" icon="checkCircle" onClick={publish} loading={busy === 'publish'} disabled={dirty || form.questions.length === 0}>
                    Publish to students
                  </Button>
                ))}
              {dirty && <span className="muted small">Save your changes before publishing.</span>}
              {!locked && (
                <ConfirmButton icon="trash" confirmLabel="Delete quiz" onConfirm={remove} loading={busy === 'delete'}>
                  Delete
                </ConfirmButton>
              )}
            </div>
          </div>
        </>
      )}
    </div>
  )
}
