import { useAuth } from '../context/AuthContext'
import { api } from '../lib/api'
import { useAsync } from '../lib/useAsync'
import { KIND_LABEL, STATUS_LABEL, TIER_META, dateTime, pct } from '../lib/format'
import Icon from '../components/Icon'
import RecommendationList from '../components/Recommendations'
import { ProgressRing, TopicBars } from '../components/charts'
import {
  Card,
  EmptyState,
  ErrorState,
  LinkButton,
  PageHeader,
  PageSkeleton,
  ProgressBar,
  StatTile,
  TierBadge,
} from '../components/ui'

function greeting() {
  const h = new Date().getHours()
  if (h < 12) return 'Good morning'
  if (h < 17) return 'Good afternoon'
  return 'Good evening'
}

export default function CourseHome({ courseId }) {
  const course = { id: courseId }
  const { user } = useAuth()
  const { data, error, loading, reload } = useAsync(
    () => Promise.all([api.overview(course.id), api.recommendations(course.id), api.analytics(course.id)]),
    [course.id],
  )

  if (loading && !data) return <PageSkeleton />
  if (error) return <ErrorState error={error} onRetry={reload} />
  const [overview, recs, analytics] = data
  const perf = overview.performance
  const tier = TIER_META[overview.tier]
  const current = overview.modules.find((m) => m.position === overview.currentModulePosition)
  const recent = [...analytics.timeline].reverse().slice(0, 5)
  const firstName = (user?.fullName || '').split(' ')[0]

  return (
    <div className="page">
      <PageHeader
        eyebrow={`${overview.course.subjectCode} · ${overview.course.title} · ${overview.course.teacherName}`}
        title={`${greeting()}, ${firstName}`}
        description={tier.description + '.'}
        actions={
          current ? (
            <LinkButton href={`#/courses/${course.id}/modules/${current.position}`} iconRight="arrowRight">
              Continue Module {current.position}
            </LinkButton>
          ) : (
            <LinkButton href={`#/courses/${course.id}/path`} variant="secondary">
              View modules
            </LinkButton>
          )
        }
      />

      {overview.tier === 'UNCLASSIFIED' && (
        <div className="baseline-banner card card-padded">
          <div>
            <p className="eyebrow">Module 1 assessment</p>
            <h2>
              {perf.baselineRequired === 0
                ? 'Your teacher is preparing the Module 1 quizzes'
                : `${perf.baselineSubmitted} of ${perf.baselineRequired} Module 1 quizzes complete`}
            </h2>
            <p className="muted">
              You are placed as Top, Average or Slow once every Module 1 quiz is submitted. Then Modules 2–5 are written for your level.
              Each quiz can be taken once.
            </p>
          </div>
          <div className="baseline-steps" aria-hidden>
            {Array.from({ length: perf.baselineRequired }).map((_, i) => (
              <span key={i} className={`baseline-step ${i < perf.baselineSubmitted ? 'baseline-step-done' : ''}`}>
                {i < perf.baselineSubmitted ? <Icon name="check" size={14} strokeWidth={2.6} /> : i + 1}
              </span>
            ))}
          </div>
        </div>
      )}

      <div className="grid grid-4 mt-6">
        <StatTile
          label="Cumulative score"
          icon="trendUp"
          value={perf.answeredQuestions ? pct(perf.cumulativePercent) : '—'}
          hint={perf.answeredQuestions ? `${perf.correctAnswers} of ${perf.answeredQuestions} answers correct` : 'No quizzes submitted yet'}
        />
        <StatTile label="Learning path" icon="compass" value={<TierBadge tier={overview.tier} size="lg" />} hint={overview.classifiedAt ? `First placed ${dateTime(overview.classifiedAt)}` : 'Set after the Module 1 quizzes'} />
        <StatTile
          label="Course progress"
          icon="layers"
          value={pct(overview.progress.percentComplete, 0)}
          hint={`${overview.progress.quizzesSubmitted} of ${overview.progress.quizzesAssigned} assigned quizzes`}
        >
          <ProgressBar value={overview.progress.quizzesSubmitted} max={overview.progress.quizzesAssigned} label="Course progress" />
        </StatTile>
        <StatTile
          label="Weak topics"
          icon="target"
          value={analytics.weakTopics.length}
          hint={analytics.weakTopics.length ? `Focus: ${analytics.weakTopics[0].topicName}` : analytics.topics.length ? 'None below 60%' : 'Appears after your first quiz'}
        />
      </div>

      <div className="grid grid-dash mt-6">
        <Card
          title="Recommended next steps"
          subtitle="Based on your quiz results and current module"
          action={
            <a className="link-button" href={`#/courses/${course.id}/plan`}>
              Full study plan
            </a>
          }
        >
          {recs.length ? (
            <RecommendationList items={recs} courseId={course.id} limit={4} />
          ) : (
            <EmptyState icon="checkCircle" title="You're all caught up">
              Nothing pending in your modules right now.
            </EmptyState>
          )}
        </Card>

        <Card
          title="Topic mastery"
          subtitle="Accuracy per topic across every quiz"
          action={
            analytics.topics.length > 0 && (
              <a className="link-button" href={`#/courses/${course.id}/weak-topics`}>
                Details
              </a>
            )
          }
        >
          {analytics.topics.length ? (
            <TopicBars topics={analytics.topics.slice(0, 6)} compact />
          ) : (
            <EmptyState icon="chart" title="No topic data yet">
              Submit a Module 1 quiz to see how you're doing on each topic.
            </EmptyState>
          )}
        </Card>
      </div>

      <div className="grid grid-dash mt-6">
        <Card title="Modules" subtitle={`${overview.progress.modulesCompleted} of ${overview.progress.modulesTotal} modules complete`}>
          <ol className="path-mini">
            {overview.modules.map((m) => (
              <li key={m.id} className={`path-mini-item path-${m.status.toLowerCase()}`}>
                <span className="path-mini-dot" aria-hidden>
                  {m.status === 'COMPLETED' ? <Icon name="check" size={13} strokeWidth={2.6} /> : m.status === 'LOCKED' ? <Icon name="lock" size={12} /> : m.position}
                </span>
                <a href={m.status === 'LOCKED' ? `#/courses/${course.id}/path` : `#/courses/${course.id}/modules/${m.position}`} className="path-mini-body">
                  <span className="path-mini-title">{m.title}</span>
                  <span className="muted small">
                    {STATUS_LABEL[m.status]}
                    {m.status !== 'LOCKED' && ` · ${m.submittedQuizzes}/${m.assignedQuizzes} quizzes`}
                    {m.position > 1 && m.personalization === 'READY' && ' · personalised'}
                  </span>
                </a>
                {m.averageScore !== null && <span className="path-mini-score">{pct(m.averageScore)}</span>}
              </li>
            ))}
          </ol>
        </Card>

        <Card title="Recent activity" subtitle="Your latest submissions">
          {recent.length ? (
            <ul className="activity">
              {recent.map((a) => (
                <li key={a.attemptId}>
                  <a href={`#/attempts/${a.attemptId}`} className="activity-item">
                    <ProgressRing value={a.scorePercent} size={44} stroke={5} />
                    <span className="activity-body">
                      <span className="activity-title">{a.quizTitle}</span>
                      <span className="muted small">
                        {KIND_LABEL[a.kind]} · {dateTime(a.submittedAt)}
                      </span>
                    </span>
                    <Icon name="arrowRight" size={16} className="muted" />
                  </a>
                </li>
              ))}
            </ul>
          ) : (
            <EmptyState icon="clock" title="No activity yet">
              Your quiz submissions will appear here.
            </EmptyState>
          )}
        </Card>
      </div>
    </div>
  )
}
