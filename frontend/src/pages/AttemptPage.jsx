import { useEffect } from 'react'
import { useCourses } from '../context/CourseContext'
import { api } from '../lib/api'
import { useAsync } from '../lib/useAsync'
import AttemptReview from '../components/AttemptReview'
import { ErrorState, PageHeader, PageSkeleton } from '../components/ui'

export default function AttemptPage({ attemptId }) {
  const { data, error, loading, reload } = useAsync(() => api.attempt(attemptId), [attemptId])
  const { setActive } = useCourses()
  const courseId = data?.courseId
  useEffect(() => {
    if (courseId) setActive(courseId)
  }, [courseId, setActive])
  if (loading && !data) return <PageSkeleton />
  if (error) {
    return (
      <div className="page">
        <PageHeader back={{ href: '#/', label: 'My courses' }} title="Quiz result" />
        <ErrorState error={error} onRetry={reload} />
      </div>
    )
  }
  return (
    <div className="page">
      <PageHeader
        back={{ href: `#/courses/${data.courseId}/modules/${data.modulePosition}`, label: `Module ${data.modulePosition}: ${data.moduleTitle}` }}
        eyebrow="Quiz result"
        title={data.quizTitle}
      />
      <AttemptReview result={data} />
    </div>
  )
}
