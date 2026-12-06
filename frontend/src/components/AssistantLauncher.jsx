import { useEffect, useState } from 'react'
import { useCourses } from '../context/CourseContext'
import ChatPanel from './ChatPanel'
import Icon from './Icon'

const SHOWN_ON = new Set(['courseHome', 'path', 'module', 'analytics', 'weakTopics', 'plan', 'quiz', 'attempt'])

/** What the student has open, so the assistant can use that module's material (or knows a quiz is in progress). */
function contextFor(route) {
  if (route.name === 'module') return { context: { modulePosition: route.params[1] }, label: `Module ${route.params[1]}` }
  if (route.name === 'quiz') return { context: { quizId: route.params[0] }, label: 'This quiz' }
  return { context: null, label: null }
}

/** Floating "Ask NOVA" bubble that opens the study chat in a side drawer on student pages. */
export default function AssistantLauncher({ route }) {
  const { activeCourse } = useCourses()
  const [open, setOpen] = useState(false)
  const [mounted, setMounted] = useState(false)
  const visible = !!activeCourse && activeCourse.open !== false && SHOWN_ON.has(route.name)

  useEffect(() => {
    if (!open) return undefined
    const onKey = (e) => {
      if (e.key === 'Escape') setOpen(false)
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [open])

  if (!visible) return null
  const { context, label } = contextFor(route)

  const show = () => {
    setMounted(true)
    setOpen(true)
  }

  return (
    <>
      {!open && (
        <button type="button" className="assistant-fab" onClick={show} aria-label="Open the AI study assistant">
          <Icon name="sparkles" size={20} />
          <span>Ask NOVA</span>
        </button>
      )}
      {mounted && (
        <>
          {open && <div className="drawer-scrim" onClick={() => setOpen(false)} aria-hidden />}
          <aside className={`assistant-drawer ${open ? 'assistant-drawer-open' : ''}`} aria-label="AI study assistant" aria-hidden={!open}>
            <header className="assistant-drawer-head">
              <span className="msg-avatar" aria-hidden>
                <Icon name="sparkles" size={16} />
              </span>
              <div className="assistant-drawer-title">
                <strong>Study assistant</strong>
                <span className="muted small">{activeCourse.subjectCode} · {activeCourse.title}</span>
              </div>
              <a
                className="icon-button"
                href={`#/courses/${activeCourse.id}/assistant`}
                title="Open full page"
                aria-label="Open the assistant as a full page"
                onClick={() => setOpen(false)}
              >
                <Icon name="layers" size={18} />
              </a>
              <button type="button" className="icon-button" onClick={() => setOpen(false)} aria-label="Close the assistant">
                <Icon name="x" size={18} />
              </button>
            </header>
            <ChatPanel key={activeCourse.id} courseId={activeCourse.id} context={context} contextLabel={label} compact active={open} />
          </aside>
        </>
      )}
    </>
  )
}
