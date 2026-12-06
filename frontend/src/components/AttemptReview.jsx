import { KIND_LABEL, TIER_META, dateTime, pct } from '../lib/format'
import Icon from './Icon'
import Markdown from './Markdown'
import { ProgressRing } from './charts'
import { Alert, Badge, Card, LinkButton, TierBadge } from './ui'

function ClassificationBanner({ c, justSubmitted }) {
  if (!justSubmitted) return null
  if (c.currentTier === 'UNCLASSIFIED') {
    const left = c.baselineRequired - c.baselineSubmitted
    return (
      <Alert tone="info" icon="target" title={`${left} Module 1 ${left === 1 ? 'quiz' : 'quizzes'} to go`}>
        You will be placed as Top, Average or Slow when all {c.baselineRequired} Module 1 quizzes are submitted.
      </Alert>
    )
  }
  if (!c.changed) {
    return (
      <Alert tone="info" icon="compass" title={`Your level stays: ${TIER_META[c.currentTier].label}`}>
        Cumulative score: {pct(c.cumulativePercent)} ({c.correctAnswers} of {c.answeredQuestions} correct).
      </Alert>
    )
  }
  const first = c.previousTier === 'UNCLASSIFIED'
  return (
    <div className="tier-change card card-padded">
      <span className="tier-change-icon">
        <Icon name={first ? 'sparkles' : 'compass'} size={22} />
      </span>
      <div>
        <p className="eyebrow">{first ? 'Module 1 complete' : 'Your level changed'}</p>
        <h2>
          {first ? 'You have been placed' : 'You are now'}: <TierBadge tier={c.currentTier} size="lg" />
        </h2>
        <p className="muted">
          Cumulative score {pct(c.cumulativePercent)} ({c.correctAnswers} of {c.answeredQuestions} correct). {TIER_META[c.currentTier].description}.{' '}
          {first ? 'Module 2 is now open, and its notes are written for you when you open it.' : 'Your module notes and special quizzes are being rewritten for your new level.'}
        </p>
      </div>
    </div>
  )
}

export default function AttemptReview({ result, justSubmitted = false }) {
  const c = result.classification
  const wrong = result.review.filter((r) => !r.correct).length
  const courseId = result.courseId

  return (
    <>
      <ClassificationBanner c={c} justSubmitted={justSubmitted} />

      <div className="grid grid-result mt-4">
        <Card className="result-score">
          <ProgressRing value={result.scorePercent} size={140} stroke={12} label="Quiz score" sublabel={`${result.correctCount}/${result.totalCount} correct`} />
          <dl className="result-facts">
            <div>
              <dt>Quiz</dt>
              <dd>
                {KIND_LABEL[result.quizKind]} · Module {result.modulePosition}
              </dd>
            </div>
            <div>
              <dt>Submitted</dt>
              <dd>{dateTime(result.submittedAt)}</dd>
            </div>
            <div>
              <dt>Cumulative score</dt>
              <dd>{pct(c.cumulativePercent)}</dd>
            </div>
          </dl>
          <div className="result-actions">
            <LinkButton href={`#/courses/${courseId}/modules/${result.modulePosition}`} variant="secondary" icon="arrowLeft">
              Back to module
            </LinkButton>
            {wrong > 0 && (
              <LinkButton href={`#/courses/${courseId}/assistant?ask=mistakes&quiz=${result.quizId}`} icon="sparkles">
                Explain my mistakes
              </LinkButton>
            )}
          </div>
        </Card>

        <Card title="Answer review" subtitle={wrong ? `${wrong} to revisit` : 'Every answer correct'}>
          <ol className="review-list">
            {result.review.map((item) => (
              <li key={item.questionId} className={`review-item ${item.correct ? 'review-correct' : 'review-wrong'}`}>
                <div className="review-head">
                  <span className="review-status">
                    <Icon name={item.correct ? 'checkCircle' : 'xCircle'} size={18} />
                    {item.correct ? 'Correct' : 'Incorrect'}
                  </span>
                  <Badge>{item.topicName}</Badge>
                </div>
                <Markdown text={item.prompt} className="review-prompt" />
                {item.kind === 'CODE' ? (
                  <div className="review-code">
                    <span className={`code-score ${item.correct ? 'code-score-pass' : 'code-score-fail'}`}>
                      {item.testsPassed} of {item.testsTotal} tests passed
                    </span>
                    <pre className="code-output review-code-block" aria-label="Your code">
                      {item.code || '(no code)'}
                    </pre>
                    {item.tests?.length > 0 && (
                      <details className="review-tests">
                        <summary>The tests</summary>
                        <ul>
                          {item.tests.map((t) => (
                            <li key={t.label}>
                              <strong>{t.label}</strong>
                              <code className="code-test-code">{t.code}</code>
                            </li>
                          ))}
                        </ul>
                      </details>
                    )}
                  </div>
                ) : (
                <ul className="review-options">
                  {item.options.map((o) => {
                    const isCorrect = o.id === item.correctOptionId
                    const isChosen = o.id === item.selectedOptionId
                    return (
                      <li key={o.id} className={`${isCorrect ? 'opt-correct' : ''} ${isChosen && !isCorrect ? 'opt-wrong' : ''}`}>
                        <span>{o.label}</span>
                        {(isCorrect || isChosen) && (
                          <span className="opt-tags">
                            {isChosen && <span className="opt-tag">Your answer</span>}
                            {isCorrect && <span className="opt-tag">Correct answer</span>}
                          </span>
                        )}
                      </li>
                    )
                  })}
                </ul>
                )}
                <div className="review-explanation">
                  <Icon name="bulb" size={16} />
                  <Markdown text={item.explanation} />
                </div>
              </li>
            ))}
          </ol>
        </Card>
      </div>
    </>
  )
}
