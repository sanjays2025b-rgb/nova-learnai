import { useMemo, useState } from 'react'
import { api } from '../lib/api'
import { useAsync } from '../lib/useAsync'
import ChatPanel from '../components/ChatPanel'
import Icon from '../components/Icon'
import { Card, ErrorState, PageHeader, PageSkeleton } from '../components/ui'

const ABILITIES = [
  { icon: 'sparkles', title: 'Talk it through', text: 'It remembers the chat, so you can say “simpler please” or “give another example”.' },
  { icon: 'play', title: 'Quiz me', text: 'Practice questions at your level with instant feedback. They never affect your marks.' },
  { icon: 'bulb', title: 'Hints first', text: 'Turn it on to be guided step by step instead of getting the answer straight away.' },
  { icon: 'target', title: 'Knows your results', text: 'It uses your real marks and weak topics, and says so when it doesn’t have the data.' },
]

/** What a link from another page asked for, e.g. ?ask=explain&topic=12 or ?ask=mistakes&quiz=7. */
function actionFrom(query, topics) {
  const topic = query.topic ? topics.find((t) => String(t.id) === String(query.topic)) : null
  switch (query.ask) {
    case 'mistakes':
      return { key: `mistakes:${query.quiz}`, kind: 'send', text: 'Explain the mistakes I made in this quiz and what I should review.' }
    case 'plan':
      return { key: 'plan', kind: 'send', text: 'What should I study next? Give me a short, ordered plan.' }
    case 'explain':
      return topic ? { key: `explain:${topic.id}`, kind: 'send', text: `Explain "${topic.name}" to me at my level, with an example.` } : null
    case 'practice':
      return topic ? { key: `practice:${topic.id}`, kind: 'practice', topicId: topic.id } : null
    default:
      return null
  }
}

export default function AssistantPage({ courseId, query = {} }) {
  const { data, error, loading, reload } = useAsync(
    () => Promise.all([api.overview(courseId), api.assistantTopics(courseId)]),
    [courseId],
  )
  const [focus, setFocus] = useState(null)

  const topics = useMemo(() => data?.[1] || [], [data])
  const linkedTopic = query.topic ? topics.find((t) => String(t.id) === String(query.topic)) : null
  const action = useMemo(() => (data ? actionFrom(query, topics) : null), [data, query, topics])

  if (loading && !data) return <PageSkeleton />
  if (error) return <ErrorState error={error} onRetry={reload} />
  const [overview] = data
  const openModules = overview.modules.filter((m) => m.status !== 'LOCKED')

  // A link about a quiz or topic sets the focus; otherwise the student picks one.
  const position = focus ?? (linkedTopic ? linkedTopic.modulePosition : null)
  let context = null
  let label = null
  if (query.quiz && focus === null) {
    context = { quizId: Number(query.quiz) }
    label = 'Your quiz result'
  } else if (position) {
    context = { modulePosition: Number(position) }
    label = `Module ${position}`
  }

  return (
    <div className="page page-wide">
      <PageHeader
        back={{ href: `#/courses/${courseId}`, label: 'Course home' }}
        eyebrow={`${overview.course.subjectCode} · AI study assistant`}
        title="Ask NOVA"
        description="Chat about your course, get hints, or let it quiz you. It uses your real results and your teacher’s material."
      />

      <div className="assistant mt-4">
        <section className="card chat-page" aria-label="Study chat">
          <ChatPanel courseId={courseId} context={context} contextLabel={label} autoAction={action} />
        </section>

        <aside className="assistant-side">
          <Card title="Focus">
            <label className="field">
              <span className="field-label">Use material from</span>
              <select
                className="input"
                value={position || ''}
                onChange={(e) => setFocus(e.target.value ? Number(e.target.value) : 0)}
                aria-label="Choose which module the assistant should focus on"
              >
                <option value="">The whole course</option>
                {openModules.map((m) => (
                  <option key={m.position} value={m.position}>
                    Module {m.position}: {m.title}
                  </option>
                ))}
              </select>
              <span className="field-hint">Pick a module and answers and “Quiz me” questions will use its notes.</span>
            </label>
          </Card>
          <Card title="What it can do" className="mt-4">
            <ul className="ability-list">
              {ABILITIES.map((a) => (
                <li key={a.title}>
                  <span className="ability-icon" aria-hidden>
                    <Icon name={a.icon} size={16} />
                  </span>
                  <div>
                    <strong>{a.title}</strong>
                    <p className="muted small">{a.text}</p>
                  </div>
                </li>
              ))}
            </ul>
          </Card>
        </aside>
      </div>
    </div>
  )
}
