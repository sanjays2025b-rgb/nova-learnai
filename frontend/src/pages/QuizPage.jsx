import { useEffect, useState } from 'react'
import { useCourses } from '../context/CourseContext'
import { api } from '../lib/api'
import { useAsync } from '../lib/useAsync'
import { KIND_LABEL, plural } from '../lib/format'
import Icon from '../components/Icon'
import Markdown from '../components/Markdown'
import AttemptReview from '../components/AttemptReview'
import CodeQuestion from '../components/CodeQuestion'
import { passedCount, preloadPython, runPython } from '../lib/python'
import { Alert, Badge, Button, Card, EmptyState, ErrorState, LinkButton, PageHeader, PageSkeleton, ProgressBar } from '../components/ui'

// State resets on navigation because App remounts each page with key={route.path}.
export default function QuizPage({ quizId }) {
  const { data: quiz, error, loading, reload } = useAsync(() => api.quiz(quizId), [quizId])
  const { updateTier, setActive } = useCourses()
  const quizCourseId = quiz?.courseId
  useEffect(() => {
    if (quizCourseId) setActive(quizCourseId)
  }, [quizCourseId, setActive])
  const [answers, setAnswers] = useState({})
  const [index, setIndex] = useState(0)
  const [reviewing, setReviewing] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState(null)
  const [result, setResult] = useState(null)
  const [checking, setChecking] = useState(false)
  const hasCode = !!quiz?.questions?.some((question) => question.kind === 'CODE')
  useEffect(() => {
    if (hasCode) preloadPython()
  }, [hasCode])

  if (loading && !quiz) return <PageSkeleton />
  if (error) {
    return (
      <div className="page">
        <PageHeader back={{ href: '#/', label: 'My courses' }} title="Quiz" />
        <ErrorState error={error} onRetry={reload} />
      </div>
    )
  }

  const back = { href: `#/courses/${quiz.courseId}/modules/${quiz.modulePosition}`, label: `Module ${quiz.modulePosition}: ${quiz.moduleTitle}` }

  if (result) {
    return (
      <div className="page">
        <PageHeader back={back} eyebrow="Quiz submitted" title={result.quizTitle} />
        <AttemptReview result={result} justSubmitted />
      </div>
    )
  }

  if (quiz.alreadySubmitted) {
    return (
      <div className="page">
        <PageHeader back={back} eyebrow={KIND_LABEL[quiz.kind]} title={quiz.title} />
        <EmptyState
          icon="checkCircle"
          title="You've already submitted this quiz"
          action={
            <LinkButton href={`#/attempts/${quiz.attemptId}`} iconRight="arrowRight">
              View your results
            </LinkButton>
          }
        >
          Each quiz counts once towards your cumulative score, so it can't be retaken.
        </EmptyState>
      </div>
    )
  }

  const questions = quiz.questions
  if (questions.length === 0) {
    return (
      <div className="page">
        <PageHeader back={back} title={quiz.title} />
        <EmptyState icon="file" title="This quiz has no questions" />
      </div>
    )
  }

  // A coding question counts as answered once its tests have been run; multiple choice once an option is picked.
  const isAnswered = (question) => (question.kind === 'CODE' ? !!answers[question.id]?.result : answers[question.id] !== undefined)
  const answeredCount = questions.filter(isAnswered).length
  const allAnswered = answeredCount === questions.length
  const q = questions[index]

  const choose = (questionId, optionId) => setAnswers((a) => ({ ...a, [questionId]: optionId }))

  const submit = async () => {
    if (submitting) return
    setSubmitting(true)
    setSubmitError(null)
    try {
      const payload = []
      for (const question of questions) {
        if (question.kind !== 'CODE') {
          payload.push({ questionId: question.id, optionId: answers[question.id] })
          continue
        }
        // Grade exactly the code being submitted: re-run the tests if it changed since the last run.
        let answer = answers[question.id]
        if (!answer?.result || answer.ranCode !== answer.code) {
          setChecking(true)
          const run = await runPython(answer.code, question.tests)
          answer = { ...answer, result: run, ranCode: answer.code }
          setAnswers((a) => ({ ...a, [question.id]: answer }))
        }
        payload.push({
          questionId: question.id,
          code: answer.code,
          testsPassed: passedCount(answer.result),
          testsTotal: question.tests.length,
        })
      }
      setChecking(false)
      const res = await api.submitQuiz(quiz.id, payload)
      setResult(res)
      updateTier(res.courseId, res.classification.currentTier)
    } catch (err) {
      setSubmitError(err)
    } finally {
      setSubmitting(false)
      setChecking(false)
    }
  }

  return (
    <div className="page page-narrow">
      <PageHeader back={back} eyebrow={`${KIND_LABEL[quiz.kind]} · ${plural(questions.length, 'question')}`} title={quiz.title} />

      <div className="quiz-progress">
        <ProgressBar value={answeredCount} max={questions.length} label="Questions answered" />
        <span className="muted small">
          {answeredCount} of {questions.length} answered
        </span>
      </div>

      <nav className="question-dots" aria-label="Questions">
        {questions.map((question, i) => (
          <button
            key={question.id}
            type="button"
            className={`qdot ${!reviewing && i === index ? 'qdot-active' : ''} ${isAnswered(question) ? 'qdot-done' : ''}`}
            onClick={() => {
              setReviewing(false)
              setIndex(i)
            }}
            aria-label={`Question ${i + 1}${isAnswered(question) ? ', answered' : ''}`}
          >
            {i + 1}
          </button>
        ))}
        <button type="button" className={`qdot qdot-review ${reviewing ? 'qdot-active' : ''}`} onClick={() => setReviewing(true)}>
          Review
        </button>
      </nav>

      {reviewing ? (
        <Card title="Review and submit" subtitle="Your answers are final once submitted. This quiz counts towards your classification.">
          <ol className="submit-summary">
            {questions.map((question, i) => {
              const chosen = question.kind === 'CODE' ? null : question.options.find((o) => o.id === answers[question.id])
              const ran = question.kind === 'CODE' ? answers[question.id]?.result : null
              const summary =
                question.kind === 'CODE'
                  ? ran
                    ? `Code: ${passedCount(ran)} of ${question.tests.length} tests passed${answers[question.id].ranCode !== answers[question.id].code ? ' (changed since; re-checked on submit)' : ''}`
                    : 'Code not run yet'
                  : chosen?.label
              return (
                <li key={question.id}>
                  <button
                    type="button"
                    className="link-button"
                    onClick={() => {
                      setReviewing(false)
                      setIndex(i)
                    }}
                  >
                    Question {i + 1}
                  </button>
                  <span className={summary ? '' : 'text-critical'}>{summary || 'Not answered'}</span>
                </li>
              )
            })}
          </ol>
          {submitError && (
            <Alert tone="critical" icon="alert" title={submitError.code === 'QUIZ_ALREADY_SUBMITTED' ? 'Already submitted' : 'Submission failed'}>
              {submitError.message}{' '}
              {submitError.code === 'QUIZ_ALREADY_SUBMITTED' && <a href={back.href}>Return to the module</a>}
            </Alert>
          )}
          <div className="quiz-actions">
            <Button variant="secondary" icon="arrowLeft" onClick={() => setReviewing(false)}>
              Keep editing
            </Button>
            <Button onClick={submit} loading={submitting} disabled={!allAnswered || submitting} icon="send">
              {checking ? 'Checking your code…' : allAnswered ? 'Submit quiz' : `Answer ${questions.length - answeredCount} more`}
            </Button>
          </div>
        </Card>
      ) : (
        <Card className="question-card">
          <div className="question-meta">
            <span className="muted small">
              Question {index + 1} of {questions.length}
            </span>
            <Badge>{q.topicName}</Badge>
          </div>
          <Markdown text={q.prompt} className="question-prompt" />
          {q.kind === 'CODE' ? (
            <CodeQuestion key={q.id} question={q} value={answers[q.id]} onChange={(v) => choose(q.id, v)} />
          ) : (
          <fieldset className="options">
            <legend className="sr-only">Choose one answer</legend>
            {q.options.map((o, i) => {
              const selected = answers[q.id] === o.id
              return (
                <label key={o.id} className={`option ${selected ? 'option-selected' : ''}`}>
                  <input type="radio" name={`q-${q.id}`} checked={selected} onChange={() => choose(q.id, o.id)} />
                  <span className="option-key" aria-hidden>
                    {String.fromCharCode(65 + i)}
                  </span>
                  <span className="option-label">{o.label}</span>
                  {selected && <Icon name="check" size={18} strokeWidth={2.4} className="option-tick" />}
                </label>
              )
            })}
          </fieldset>
          )}
          <div className="quiz-actions">
            <Button variant="secondary" icon="arrowLeft" disabled={index === 0} onClick={() => setIndex((i) => i - 1)}>
              Previous
            </Button>
            {index < questions.length - 1 ? (
              <Button iconRight="arrowRight" onClick={() => setIndex((i) => i + 1)}>
                Next
              </Button>
            ) : (
              <Button iconRight="arrowRight" onClick={() => setReviewing(true)}>
                Review answers
              </Button>
            )}
          </div>
        </Card>
      )}
    </div>
  )
}
