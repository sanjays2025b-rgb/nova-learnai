import { api } from '../../lib/api'
import { useAsync } from '../../lib/useAsync'
import { KIND_LABEL, PERSONALIZATION_LABEL, STATUS_LABEL, dateTime, pct, plural } from '../../lib/format'
import Icon from '../../components/Icon'
import { ScoreTimeline, TopicBars } from '../../components/charts'
import { Badge, Card, EmptyState, ErrorState, MasteryBadge, PageHeader, PageSkeleton, StatTile, TierBadge } from '../../components/ui'

const STATUS_TONE = { LOCKED: 'neutral', AVAILABLE: 'info', IN_PROGRESS: 'warning', COMPLETED: 'good' }
const PERS_TONE = { READY: 'good', PENDING: 'neutral', GENERATING: 'info', FAILED: 'critical' }

export default function StudentDetail({ courseId, studentId }) {
  const { data, error, loading, reload } = useAsync(() => api.teacher.student(courseId, studentId), [courseId, studentId])
  if (loading && !data) return <PageSkeleton />
  if (error)
    return (
      <div className="page">
        <PageHeader back={{ href: `#/teacher/courses/${courseId}/students`, label: 'Students' }} title="Student" />
        <ErrorState error={error} onRetry={reload} />
      </div>
    )

  const a = data.analytics
  const perf = a.performance

  return (
    <div className="page">
      <PageHeader
        back={{ href: `#/teacher/courses/${courseId}/students`, label: 'All students' }}
        eyebrow={`${data.courseTitle} · joined ${dateTime(data.enrolledAt)}`}
        title={data.fullName}
        description={`@${data.username}`}
        actions={<TierBadge tier={a.tier} size="lg" />}
      />

      <div className="grid grid-4">
        <StatTile
          label="Cumulative score"
          icon="trendUp"
          value={perf.answeredQuestions ? pct(perf.cumulativePercent) : '—'}
          hint={perf.answeredQuestions ? `${perf.correctAnswers} of ${perf.answeredQuestions} answers correct` : 'No quizzes submitted'}
        />
        <StatTile label="Level" icon="compass" value={<TierBadge tier={a.tier} size="lg" />} hint="Top 80%+ · Average 50–79.99% · Slow below 50%" />
        <StatTile label="Quizzes submitted" icon="file" value={perf.quizzesSubmitted} hint={`Module 1: ${perf.baselineSubmitted}/${perf.baselineRequired}`} />
        <StatTile label="Weak topics" icon="target" value={a.weakTopics.length} hint={a.weakTopics[0] ? `Weakest: ${a.weakTopics[0].topicName}` : 'None below 60%'} />
      </div>

      <div className="grid grid-2 mt-6">
        <Card title="Scores over time" subtitle="Each quiz, and the cumulative score that sets the level">
          {a.timeline.length ? <ScoreTimeline points={a.timeline} /> : <EmptyState icon="chart" title="No submissions yet" />}
        </Card>
        <Card title="Topics" subtitle="Accuracy per topic across every quiz">
          {a.topics.length ? <TopicBars topics={a.topics} /> : <EmptyState icon="target" title="No topic data yet" />}
        </Card>
      </div>

      <h2 className="section-title mt-8">Modules and personalisation</h2>
      <ol className="module-list">
        {data.modules.map((m) => (
          <li key={m.position} className="module-card module-card-static">
            <span className="module-number">{m.position}</span>
            <div className="module-body">
              <div className="module-title-row">
                <h3>{m.title}</h3>
                <Badge tone={STATUS_TONE[m.status]}>{STATUS_LABEL[m.status]}</Badge>
              </div>
              {m.position > 1 && (
                <p className="small">
                  {m.personalization ? (
                    <>
                      <Badge tone={PERS_TONE[m.personalization]} icon="sparkles">
                        Notes {PERSONALIZATION_LABEL[m.personalization].toLowerCase()}
                      </Badge>{' '}
                      {m.adaptedForTier && (
                        <span className="muted">
                          written for <TierBadge tier={m.adaptedForTier} />
                          {m.personalizedAt && ` on ${dateTime(m.personalizedAt)}`}
                        </span>
                      )}
                      {m.personalizationError && <span className="text-critical block">{m.personalizationError}</span>}
                    </>
                  ) : (
                    <span className="muted">Not opened yet — notes are written when the student first opens the module.</span>
                  )}
                </p>
              )}
              {m.specialQuizzes.length > 0 && (
                <ul className="special-list">
                  {m.specialQuizzes.map((q) => (
                    <li key={q.id}>
                      <Icon name="sparkles" size={13} /> {q.title} · {plural(q.questionCount, 'question')}
                      {q.submitted ? <strong> · {pct(q.scorePercent)}</strong> : <span className="muted"> · not taken</span>}
                    </li>
                  ))}
                </ul>
              )}
            </div>
          </li>
        ))}
      </ol>

      <h2 className="section-title mt-8">Submissions</h2>
      {a.timeline.length === 0 ? (
        <EmptyState icon="file" title="No submissions yet" />
      ) : (
        <div className="card table-wrap">
          <table className="table">
            <thead>
              <tr>
                <th>Quiz</th>
                <th>Type</th>
                <th className="num">Score</th>
                <th className="num">Cumulative after</th>
                <th>Submitted</th>
              </tr>
            </thead>
            <tbody>
              {[...a.timeline].reverse().map((t) => (
                <tr key={t.attemptId}>
                  <td>{t.quizTitle}</td>
                  <td>{KIND_LABEL[t.kind]}</td>
                  <td className="num">{pct(t.scorePercent)}</td>
                  <td className="num">{pct(t.cumulativePercent)}</td>
                  <td className="small">{dateTime(t.submittedAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {a.weakTopics.length > 0 && (
        <>
          <h2 className="section-title mt-8">Weak topics</h2>
          <ul className="weak-inline">
            {a.weakTopics.map((t) => (
              <li key={t.topicId} className="card card-padded">
                <strong>{t.topicName}</strong>
                <span className="muted small">
                  Module {t.modulePosition} · {t.correct}/{t.total} correct ({pct(t.percent)})
                </span>
                <MasteryBadge mastery={t.mastery} />
              </li>
            ))}
          </ul>
        </>
      )}
    </div>
  )
}
