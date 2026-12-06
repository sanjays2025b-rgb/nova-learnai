import Icon from './Icon'
import { Badge } from './ui'

const TYPE_ICON = {
  START_BASELINE: 'target',
  REVIEW_WEAK_TOPIC: 'alert',
  TAKE_QUIZ: 'play',
  STUDY_MODULE: 'book',
  WAIT_FOR_TEACHER: 'clock',
  COURSE_COMPLETE: 'checkCircle',
}

const PRIORITY_TONE = { HIGH: 'critical', MEDIUM: 'info', LOW: 'neutral' }
const PRIORITY_LABEL = { HIGH: 'High priority', MEDIUM: 'Recommended', LOW: 'Optional' }

function recommendationHref(rec, courseId) {
  switch (rec.targetType) {
    case 'QUIZ':
      return `#/quizzes/${rec.targetId}`
    case 'MODULE':
      return `#/courses/${courseId}/modules/${rec.modulePosition}`
    default:
      return null
  }
}

export default function RecommendationList({ items, courseId, limit }) {
  const list = limit ? items.slice(0, limit) : items
  return (
    <ul className="rec-list">
      {list.map((rec, i) => {
        const href = recommendationHref(rec, courseId)
        const body = (
          <>
            <span className={`rec-icon rec-icon-${rec.type.toLowerCase()}`}>
              <Icon name={TYPE_ICON[rec.type] || 'arrowRight'} size={17} />
            </span>
            <span className="rec-body">
              <span className="rec-title">{rec.title}</span>
              <span className="rec-reason">{rec.reason}</span>
            </span>
            <span className="rec-side">
              <Badge tone={PRIORITY_TONE[rec.priority]}>{PRIORITY_LABEL[rec.priority]}</Badge>
              {href && <Icon name="arrowRight" size={16} className="rec-arrow" />}
            </span>
          </>
        )
        return (
          <li key={`${rec.type}-${rec.targetId ?? rec.modulePosition ?? ''}-${i}`}>
            {href ? (
              <a className="rec-item" href={href}>
                {body}
              </a>
            ) : (
              <div className="rec-item">{body}</div>
            )}
          </li>
        )
      })}
    </ul>
  )
}
