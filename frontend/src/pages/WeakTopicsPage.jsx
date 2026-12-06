import { api } from '../lib/api'
import { useAsync } from '../lib/useAsync'
import { pct } from '../lib/format'
import Icon from '../components/Icon'
import { TopicBars } from '../components/charts'
import { Card, EmptyState, ErrorState, LinkButton, MasteryBadge, PageHeader, PageSkeleton } from '../components/ui'

export default function WeakTopicsPage({ courseId }) {
  const { data, error, loading, reload } = useAsync(() => api.analytics(courseId), [courseId])
  if (loading && !data) return <PageSkeleton />
  if (error) return <ErrorState error={error} onRetry={reload} />
  const { topics, weakTopics } = data
  const developing = topics.filter((t) => t.mastery === 'DEVELOPING')
  const strong = topics.filter((t) => t.mastery === 'STRONG')

  return (
    <div className="page">
      <PageHeader
        eyebrow="Weak-topic dashboard"
        title="Where to focus"
        description="A topic is weak when you've answered at least two questions on it and scored below 60%."
      />

      {topics.length === 0 ? (
        <EmptyState icon="target" title="No topic data yet">
          Submit a quiz and your topic-by-topic breakdown will appear here.
        </EmptyState>
      ) : (
        <>
          <div className="grid grid-3">
            <div className="card card-padded focus-count focus-critical">
              <Icon name="alert" size={18} />
              <span className="focus-number">{weakTopics.length}</span>
              <span>Weak topics (below 60%)</span>
            </div>
            <div className="card card-padded focus-count focus-info">
              <Icon name="compass" size={18} />
              <span className="focus-number">{developing.length}</span>
              <span>Developing (60 to 79%)</span>
            </div>
            <div className="card card-padded focus-count focus-good">
              <Icon name="checkCircle" size={18} />
              <span className="focus-number">{strong.length}</span>
              <span>Strong (80% and above)</span>
            </div>
          </div>

          <h2 className="section-title mt-8">Weak topics</h2>
          {weakTopics.length === 0 ? (
            <Card>
              <EmptyState icon="checkCircle" title="No weak topics right now">
                Nothing is below the 60% threshold. Keep going to maintain it.
              </EmptyState>
            </Card>
          ) : (
            <div className="grid grid-2">
              {weakTopics.map((t) => (
                <article key={t.topicId} className="card card-padded weak-card">
                  <div className="weak-card-head">
                    <div>
                      <p className="eyebrow">Module {t.modulePosition}</p>
                      <h3>{t.topicName}</h3>
                    </div>
                    <MasteryBadge mastery={t.mastery} />
                  </div>
                  <div className="weak-score">
                    <span className="weak-score-number">{pct(t.percent)}</span>
                    <span className="muted">
                      {t.correct} of {t.total} answers correct
                    </span>
                  </div>
                  <div className="weak-actions">
                    <LinkButton href={`#/courses/${courseId}/modules/${t.modulePosition}`} variant="secondary" size="sm" icon="book">
                      Revisit module
                    </LinkButton>
                    <LinkButton href={`#/courses/${courseId}/assistant?ask=explain&topic=${t.topicId}`} variant="secondary" size="sm" icon="sparkles">
                      Explain it
                    </LinkButton>
                    <LinkButton href={`#/courses/${courseId}/assistant?ask=practice&topic=${t.topicId}`} size="sm" icon="play">
                      Practise
                    </LinkButton>
                  </div>
                </article>
              ))}
            </div>
          )}

          <Card title="All topics" subtitle="Tick marks at 60% and 80%" className="mt-6">
            <TopicBars topics={topics} />
          </Card>
        </>
      )}
    </div>
  )
}
