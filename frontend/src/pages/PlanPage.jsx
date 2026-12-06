import { api } from '../lib/api'
import { useAsync } from '../lib/useAsync'
import { TIER_META } from '../lib/format'
import RecommendationList from '../components/Recommendations'
import { Card, EmptyState, ErrorState, LinkButton, PageHeader, PageSkeleton, TierBadge } from '../components/ui'

export default function PlanPage({ courseId }) {
  const { data, error, loading, reload } = useAsync(
    () => Promise.all([api.recommendations(courseId), api.overview(courseId)]),
    [courseId],
  )
  if (loading && !data) return <PageSkeleton />
  if (error) return <ErrorState error={error} onRetry={reload} />
  const [recs, overview] = data
  const high = recs.filter((r) => r.priority === 'HIGH')
  const rest = recs.filter((r) => r.priority !== 'HIGH')

  return (
    <div className="page">
      <PageHeader
        eyebrow="Learning recommendations"
        title="Your study plan"
        description="Generated from your weak topics, pending assessments and current learning path. It updates after every submission."
        actions={
          <LinkButton href={`#/courses/${courseId}/assistant?ask=plan`} variant="secondary" icon="sparkles">
            Ask the assistant
          </LinkButton>
        }
      />

      <div className="plan-path card card-padded">
        <TierBadge tier={overview.tier} size="lg" />
        <span className="muted">{TIER_META[overview.tier].description}.</span>
      </div>

      {recs.length === 0 ? (
        <EmptyState icon="checkCircle" title="Nothing pending">
          Nothing outstanding in your modules.
        </EmptyState>
      ) : (
        <div className="grid grid-2 mt-6">
          <Card title="Do these first" subtitle="High-priority steps">
            {high.length ? <RecommendationList items={high} courseId={courseId} /> : <p className="muted">No urgent items.</p>}
          </Card>
          <Card title="Then" subtitle="Recommended and optional steps">
            {rest.length ? <RecommendationList items={rest} courseId={courseId} /> : <p className="muted">Nothing else right now.</p>}
          </Card>
        </div>
      )}
    </div>
  )
}
