import { api } from '../lib/api'
import { useAsync } from '../lib/useAsync'
import { KIND_LABEL, STATUS_LABEL, TIER_META, dateTime, pct } from '../lib/format'
import { ScoreTimeline, TopicBars } from '../components/charts'
import { Card, EmptyState, ErrorState, LinkButton, PageHeader, PageSkeleton, StatTile, TierBadge } from '../components/ui'

export default function AnalyticsPage({ courseId }) {
  const { data, error, loading, reload } = useAsync(
    () => Promise.all([api.analytics(courseId), api.attempts(courseId)]),
    [courseId],
  )
  if (loading && !data) return <PageSkeleton />
  if (error) return <ErrorState error={error} onRetry={reload} />
  const [a, history] = data
  const perf = a.performance
  const best = a.timeline.reduce((m, p) => (m === null || Number(p.scorePercent) > Number(m.scorePercent) ? p : m), null)

  if (perf.quizzesSubmitted === 0) {
    return (
      <div className="page">
        <PageHeader eyebrow="Performance analytics" title="Your performance" />
        <EmptyState
          icon="chart"
          title="No results to analyse yet"
          action={
            <LinkButton href={`#/courses/${courseId}/modules/1`} iconRight="arrowRight">
              Start Module 1
            </LinkButton>
          }
        >
          Analytics appear after your first quiz submission. Every number here comes from your own submitted answers.
        </EmptyState>
      </div>
    )
  }

  return (
    <div className="page">
      <PageHeader eyebrow="Performance analytics" title="Your performance" description="Every figure is calculated from your submitted quiz answers." />

      <div className="grid grid-4">
        <StatTile label="Cumulative score" icon="trendUp" value={pct(perf.cumulativePercent)} hint={`${perf.correctAnswers} of ${perf.answeredQuestions} correct`} />
        <StatTile label="Learning path" icon="compass" value={<TierBadge tier={a.tier} size="lg" />} hint={TIER_META[a.tier].description} />
        <StatTile label="Quizzes submitted" icon="file" value={perf.quizzesSubmitted} hint={`Module 1: ${perf.baselineSubmitted}/${perf.baselineRequired}`} />
        <StatTile label="Best quiz" icon="sparkles" value={best ? pct(best.scorePercent) : '—'} hint={best?.quizTitle} />
      </div>

      <Card title="Score over time" subtitle="Your cumulative score decides your learning path. Dashed lines mark the 50% and 80% thresholds." className="mt-6">
        <ScoreTimeline points={a.timeline} />
      </Card>

      <div className="grid grid-2 mt-6">
        <Card title="Performance by topic" subtitle="Tick marks at 60% (weak below) and 80% (strong above)">
          <TopicBars topics={a.topics} />
        </Card>

        <div>
          <Card title="Performance by module">
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Module</th>
                    <th>Status</th>
                    <th className="num">Correct</th>
                    <th className="num">Score</th>
                  </tr>
                </thead>
                <tbody>
                  {a.modules.map((m) => (
                    <tr key={m.position}>
                      <td>
                        <strong>{m.position}.</strong> {m.title}
                      </td>
                      <td>{STATUS_LABEL[m.status]}</td>
                      <td className="num">{m.total ? `${m.correct}/${m.total}` : '—'}</td>
                      <td className="num">{pct(m.percent)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </Card>

          <Card title="Classification history" className="mt-4">
            {a.tierHistory.length ? (
              <ol className="tier-timeline">
                {a.tierHistory.map((h, i) => (
                  <li key={i}>
                    <TierBadge tier={h.tier} />
                    <span>at {pct(h.cumulativePercent)} cumulative</span>
                    <span className="muted small">{dateTime(h.changedAt)}</span>
                  </li>
                ))}
              </ol>
            ) : (
              <p className="muted">Your level is set when every Module 1 quiz is complete.</p>
            )}
          </Card>
        </div>
      </div>

      <Card title="Quiz history" subtitle="Each quiz can be submitted once" className="mt-6">
        <div className="table-wrap">
          <table className="table">
            <thead>
              <tr>
                <th>Quiz</th>
                <th>Type</th>
                <th>Module</th>
                <th>Submitted</th>
                <th className="num">Correct</th>
                <th className="num">Score</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {history.map((h) => (
                <tr key={h.attemptId}>
                  <td>{h.quizTitle}</td>
                  <td>{KIND_LABEL[h.kind]}</td>
                  <td>{h.modulePosition}</td>
                  <td>{dateTime(h.submittedAt)}</td>
                  <td className="num">
                    {h.correctCount}/{h.totalCount}
                  </td>
                  <td className="num">{pct(h.scorePercent)}</td>
                  <td className="num">
                    <a href={`#/attempts/${h.attemptId}`} className="link-button">
                      Review
                    </a>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </Card>
    </div>
  )
}
