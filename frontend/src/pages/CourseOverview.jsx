import { api } from '../lib/api'
import { useAsync } from '../lib/useAsync'
import { PERSONALIZATION_LABEL, STATUS_LABEL, TIER_META, pct, plural } from '../lib/format'
import Icon from '../components/Icon'
import { ProgressRing } from '../components/charts'
import { Badge, Card, ErrorState, PageHeader, PageSkeleton, ProgressBar, TierBadge } from '../components/ui'

const STATUS_TONE = { LOCKED: 'neutral', AVAILABLE: 'info', IN_PROGRESS: 'warning', COMPLETED: 'good' }
const STATUS_ICON = { LOCKED: 'lock', AVAILABLE: 'play', IN_PROGRESS: 'clock', COMPLETED: 'checkCircle' }

const PATHS = [
  { tier: 'TOP', range: '80% and above', text: 'Deeper notes with extension ideas, and a harder challenge quiz.' },
  { tier: 'AVERAGE', range: '50% to 79.99%', text: 'Guided notes with worked examples, and a practice quiz on weak topics.' },
  { tier: 'SLOW', range: 'Below 50%', text: 'Simpler step-by-step notes, and two short easier quizzes.' },
]

export default function CourseOverview({ courseId }) {
  const { data, error, loading, reload } = useAsync(() => api.overview(courseId), [courseId])
  if (loading && !data) return <PageSkeleton />
  if (error) return <ErrorState error={error} onRetry={reload} />
  const o = data
  const perf = o.performance

  return (
    <div className="page">
      <PageHeader
        back={{ href: `#/courses/${courseId}`, label: 'Course home' }}
        eyebrow={`${o.course.subjectCode} · ${o.course.teacherName}`}
        title={o.course.title}
        description={o.course.description}
      />

      <div className="grid grid-overview">
        <Card className="overview-summary">
          <div className="overview-summary-inner">
            <ProgressRing value={o.progress.percentComplete} size={132} stroke={11} label="Course progress" sublabel="complete" />
            <dl className="overview-facts">
              <div>
                <dt>Learning path</dt>
                <dd>
                  <TierBadge tier={o.tier} size="lg" />
                </dd>
              </div>
              <div>
                <dt>Cumulative score</dt>
                <dd>{perf.answeredQuestions ? `${pct(perf.cumulativePercent)} (${perf.correctAnswers}/${perf.answeredQuestions})` : 'No quizzes yet'}</dd>
              </div>
              <div>
                <dt>Modules</dt>
                <dd>
                  {o.progress.modulesCompleted} of {o.progress.modulesTotal} complete
                </dd>
              </div>
              <div>
                <dt>Quizzes</dt>
                <dd>
                  {o.progress.quizzesSubmitted} of {o.progress.quizzesAssigned} submitted
                </dd>
              </div>
            </dl>
          </div>
        </Card>

        <Card title="How Modules 2–5 adapt" subtitle="Your level follows your cumulative score across every quiz">
          <ul className="path-rules">
            {PATHS.map((p) => (
              <li key={p.tier} className={o.tier === p.tier ? 'path-rule-active' : ''}>
                <TierBadge tier={p.tier} />
                <div>
                  <strong>{p.range}</strong>
                  <span className="muted small">{p.text}</span>
                </div>
                {o.tier === p.tier && <span className="you-are-here">You</span>}
              </li>
            ))}
          </ul>
          {o.tier === 'UNCLASSIFIED' && (
            <p className="muted small mt-3">
              {TIER_META.UNCLASSIFIED.description}: {perf.baselineSubmitted} of {perf.baselineRequired} Module 1 quizzes submitted.
            </p>
          )}
        </Card>
      </div>

      <h2 className="section-title mt-8">Modules</h2>
      <ol className="module-list">
        {o.modules.map((m) => {
          const locked = m.status === 'LOCKED'
          const Wrapper = locked ? 'div' : 'a'
          return (
            <li key={m.id}>
              <Wrapper
                className={`module-card ${locked ? 'module-card-locked' : ''} ${o.currentModulePosition === m.position ? 'module-card-current' : ''}`}
                href={locked ? undefined : `#/courses/${courseId}/modules/${m.position}`}
              >
                <span className="module-number">{m.position}</span>
                <div className="module-body">
                  <div className="module-title-row">
                    <h3>{m.title}</h3>
                    <Badge tone={STATUS_TONE[m.status]} icon={STATUS_ICON[m.status]}>
                      {STATUS_LABEL[m.status]}
                    </Badge>
                  </div>
                  <p className="muted">{m.summary}</p>
                  {locked ? (
                    <p className="lock-reason">
                      <Icon name="lock" size={14} />
                      {o.tier === 'UNCLASSIFIED'
                        ? 'Unlocks when you finish every Module 1 quiz.'
                        : `Unlocks when Module ${m.position - 1} is complete.`}
                    </p>
                  ) : (
                    <div className="module-meta">
                      <span>{plural(m.materials, 'material')}</span>
                      {m.position > 1 && m.personalization && (
                        <span className={`pers-pill pers-${m.personalization.toLowerCase()}`}>
                          <Icon name="sparkles" size={12} /> Notes {PERSONALIZATION_LABEL[m.personalization].toLowerCase()}
                        </span>
                      )}
                      <span>
                        {m.submittedQuizzes}/{m.assignedQuizzes} quizzes
                      </span>
                      {m.averageScore !== null && <span>Score {pct(m.averageScore)}</span>}
                      <ProgressBar value={m.submittedQuizzes} max={m.assignedQuizzes} label={`Module ${m.position} progress`} />
                    </div>
                  )}
                </div>
                {!locked && <Icon name="arrowRight" size={18} className="module-arrow" />}
              </Wrapper>
            </li>
          )
        })}
      </ol>
    </div>
  )
}
