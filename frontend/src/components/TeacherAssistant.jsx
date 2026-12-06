import { useCallback, useEffect, useRef, useState } from 'react'
import { api } from '../lib/api'
import { useVoice } from '../lib/voice'
import { parseCommand } from '../lib/voiceCommands'
import Icon from './Icon'
import Markdown from './Markdown'
import { MicButton, ReadAloudToggle, VoiceStatus } from './Voice'
import { Alert, Button } from './ui'

const STORE_KEY = 'capilearn.teacherChat'
const SUGGESTIONS = [
  { icon: 'users', text: 'Which students need help the most?' },
  { icon: 'target', text: 'Which topics should I reteach?' },
  { icon: 'chart', text: 'Summarise how my classes are doing' },
  { icon: 'edit', text: 'Write a short encouraging message to my slow learners' },
]

/** The course the teacher has open, so NOVA lists its students one by one. */
function focusCourse(route) {
  return ['teacherCourse', 'teacherStudents', 'teacherStudent'].includes(route.name) ? route.params[0] : null
}

function loadChat() {
  try {
    const saved = JSON.parse(sessionStorage.getItem(STORE_KEY) || '[]')
    return Array.isArray(saved) ? saved.filter((m) => m && typeof m.content === 'string') : []
  } catch {
    return []
  }
}

function saveChat(messages) {
  try {
    sessionStorage.setItem(STORE_KEY, JSON.stringify(messages.slice(-40).map(({ id, role, content }) => ({ id, role, content }))))
  } catch {
    // storage unavailable: the chat lasts until the page is reloaded
  }
}

/**
 * NOVA for teachers: questions about their own classes (marks, levels, weak topics, quizzes), answered from the
 * same data as the Marks portal, by typing or by voice. The chat is kept in this browser tab only.
 */
export function TeacherChat({ route, active }) {
  const [messages, setMessages] = useState(loadChat)
  const [status, setStatus] = useState({ loading: true, ai: null, detail: null, model: null })
  const [courses, setCourses] = useState([])
  const [input, setInput] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(null)
  const abortRef = useRef(null)
  const threadRef = useRef(null)
  const inputRef = useRef(null)
  const voice = useVoice({ onHeard: (text) => heard(text) })
  const courseId = focusCourse(route)

  const refresh = useCallback(async () => {
    try {
      const [s, list] = await Promise.all([api.teacher.assistantStatus(), api.teacher.courses().catch(() => [])])
      setStatus({ loading: false, ai: s.aiAvailable, detail: s.detail, model: s.model })
      setCourses(Array.isArray(list) ? list : [])
    } catch (err) {
      setStatus({ loading: false, ai: null, detail: null, model: null, error: err })
    }
  }, [])

  useEffect(() => {
    if (active) refresh()
  }, [active, refresh])

  useEffect(() => {
    if (!active) voice.stop()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [active])

  useEffect(() => () => abortRef.current?.abort(), [])

  useEffect(() => {
    if (!busy) saveChat(messages)
    const el = threadRef.current
    if (el) el.scrollTop = el.scrollHeight
  }, [messages, busy])

  const send = async (text, { spoken = false } = {}) => {
    const message = (text ?? input).trim()
    if (!message || busy) {
      if (spoken) voice.say('I am still answering. Ask me again in a moment.')
      return
    }
    setInput('')
    setError(null)
    setBusy(true)
    const history = messages.filter((m) => m.content).map((m) => ({ role: m.role === 'USER' ? 'user' : 'assistant', content: m.content }))
    const userMsg = { id: `u-${Date.now()}`, role: 'USER', content: message }
    const reply = { id: `a-${Date.now()}`, role: 'ASSISTANT', content: '', streaming: true }
    setMessages((list) => [...list, userMsg, reply])
    const patch = (fn) => setMessages((list) => list.map((m) => (m.id === reply.id ? fn(m) : m)))
    const controller = new AbortController()
    abortRef.current = controller
    const speaker = voice.reply()
    let written = ''
    let failed = null
    let aborted = false
    let started = false
    try {
      await api.teacher.streamAssistant(
        { message, history, courseId, voice: spoken || voice.isTalking() },
        {
          onStart: () => {
            started = true
          },
          onDelta: (delta) => {
            written += delta
            speaker?.feed(written)
            patch((m) => ({ ...m, content: m.content + delta }))
          },
          onDone: (saved) => {
            if (!written) written = saved?.content || ''
            patch((m) => ({ ...m, content: saved?.content ?? m.content, streaming: false }))
          },
          onError: (err) => {
            failed = err
            setError(err)
          },
        },
        controller.signal,
      )
    } catch (err) {
      if (err?.name === 'AbortError') {
        aborted = true
        patch((m) => ({ ...m, content: m.content ? `${m.content}\n\n*(stopped)*` : '*(stopped)*' }))
      } else {
        failed = err
        setError(err)
        if (!started) {
          setMessages((list) => list.filter((m) => m.id !== reply.id && m.id !== userMsg.id))
          setInput(message)
        }
        if (err.code === 'AI_UNAVAILABLE' && !started) setStatus((s) => ({ ...s, ai: false, detail: err.message }))
      }
    } finally {
      setMessages((list) => list.filter((m) => !(m.id === reply.id && !m.content)).map((m) => (m.streaming ? { ...m, streaming: false } : m)))
      abortRef.current = null
      setBusy(false)
      if (aborted) {
        voice.hush()
        speaker?.finish('')
      } else if (speaker) speaker.finish(failed && !written ? failed.message : written)
      else if (failed && voice.isTalking()) voice.say(failed.message)
      if (!voice.isTalking()) inputRef.current?.focus()
    }
  }

  const newChat = () => {
    if (busy) return
    setMessages([])
    setError(null)
  }

  /** Something the teacher said in a voice conversation. */
  const heard = (text) => {
    const cmd = parseCommand(text, 'teacher', { courses })
    if (!cmd) return send(text, { spoken: true })
    if (cmd.type === 'stop') return voice.stop()
    if (cmd.type === 'newChat') {
      newChat()
      return voice.say('Okay, a new chat. What would you like to know?')
    }
    if (cmd.type === 'navigate') {
      voice.say(cmd.say)
      window.location.hash = cmd.href.slice(1)
    }
  }

  const offline = status.ai === false
  const empty = !status.loading && messages.length === 0

  return (
    <div className="chatpanel chatpanel-compact">
      <div className="chatpanel-bar">
        <div className="chatpanel-context">
          {courseId && (
            <span className="context-chip" title="NOVA lists this course's students one by one">
              <Icon name="book" size={12} /> {courses.find((c) => c.id === courseId)?.title || 'This course'}
            </span>
          )}
        </div>
        <div className="chatpanel-tools">
          <ReadAloudToggle voice={voice} />
          <button type="button" className="icon-button" onClick={newChat} disabled={busy} title="New chat" aria-label="Start a new chat">
            <Icon name="plus" size={18} />
          </button>
        </div>
      </div>

      <ul className="chat-thread" ref={threadRef} aria-live="polite">
        {status.loading && (
          <li className="chat-loading">
            <span className="spinner" aria-hidden /> Connecting to NOVA…
          </li>
        )}
        {status.error && (
          <li>
            <Alert tone="critical" icon="alert">{status.error.message}</Alert>
          </li>
        )}
        {empty && (
          <li className="chat-welcome">
            <span className="chat-welcome-icon" aria-hidden>
              <Icon name="sparkles" size={22} />
            </span>
            <h3>Hi! I’m NOVA, your teaching assistant.</h3>
            <p className="muted">
              Ask me about your classes: marks, levels, weak topics and quizzes. I use the same data as your Marks page. Press
              <strong> Talk</strong> to ask out loud, or say “open marks” to move around.
            </p>
            <div className="chat-suggestions">
              {SUGGESTIONS.map((s) => (
                <button key={s.text} type="button" className="suggestion" onClick={() => send(s.text)} disabled={offline || busy}>
                  <Icon name={s.icon} size={14} /> {s.text}
                </button>
              ))}
            </div>
          </li>
        )}
        {messages.map((m) => (
          <li key={m.id} className={`msg ${m.role === 'USER' ? 'msg-user' : 'msg-assistant'}`}>
            {m.role !== 'USER' && (
              <span className="msg-avatar" aria-hidden>
                <Icon name="sparkles" size={16} />
              </span>
            )}
            <div className="msg-bubble">
              {m.role === 'USER' ? (
                <p className="msg-text">{m.content}</p>
              ) : (
                <>
                  <Markdown text={m.content || ''} />
                  {m.streaming && <span className="caret" aria-hidden />}
                </>
              )}
            </div>
          </li>
        ))}
        {busy && messages.at(-1)?.streaming && !messages.at(-1)?.content && (
          <li className="chat-hint muted small">Looking at your classes… the first words can take a few seconds.</li>
        )}
      </ul>

      {(error || offline) && (
        <div className="chat-error">
          <Alert tone={offline ? 'warning' : 'critical'} icon="alert" title={offline ? 'The AI assistant is offline' : null}>
            {offline ? status.detail || 'Start the AI model (Ollama) on the computer running N.O.V.A. LearnAI.' : error.message}
          </Alert>
        </div>
      )}

      <VoiceStatus voice={voice} />

      <form
        className="composer"
        onSubmit={(e) => {
          e.preventDefault()
          send()
        }}
      >
        <textarea
          ref={inputRef}
          className="input composer-input"
          rows={1}
          placeholder={offline ? 'The assistant is offline' : 'Ask about your classes…'}
          value={input}
          maxLength={2000}
          onChange={(e) => setInput(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {
              e.preventDefault()
              send()
            }
          }}
          disabled={offline || status.loading}
          aria-label="Message NOVA, your teaching assistant"
        />
        <MicButton voice={voice} disabled={offline || status.loading} compact />
        {busy ? (
          <Button type="button" variant="secondary" icon="x" onClick={() => abortRef.current?.abort()} aria-label="Stop the reply" />
        ) : (
          <Button type="submit" icon="arrowRight" disabled={!input.trim() || offline} aria-label="Send" />
        )}
      </form>
    </div>
  )
}

/** Floating "Ask NOVA" button on every teacher page; opens the teaching assistant in a side drawer. */
export default function TeacherAssistantLauncher({ route }) {
  const [open, setOpen] = useState(false)
  const [mounted, setMounted] = useState(false)

  useEffect(() => {
    if (!open) return undefined
    const onKey = (e) => {
      if (e.key === 'Escape') setOpen(false)
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [open])

  return (
    <>
      {!open && (
        <button
          type="button"
          className="assistant-fab"
          onClick={() => {
            setMounted(true)
            setOpen(true)
          }}
          aria-label="Open NOVA, the teaching assistant"
        >
          <Icon name="sparkles" size={20} />
          <span>Ask NOVA</span>
        </button>
      )}
      {mounted && (
        <>
          {open && <div className="drawer-scrim" onClick={() => setOpen(false)} aria-hidden />}
          <aside className={`assistant-drawer ${open ? 'assistant-drawer-open' : ''}`} aria-label="NOVA teaching assistant" aria-hidden={!open}>
            <header className="assistant-drawer-head">
              <span className="msg-avatar" aria-hidden>
                <Icon name="sparkles" size={16} />
              </span>
              <div className="assistant-drawer-title">
                <strong>NOVA teaching assistant</strong>
                <span className="muted small">Answers from your classes’ marks</span>
              </div>
              <button type="button" className="icon-button" onClick={() => setOpen(false)} aria-label="Close the assistant">
                <Icon name="x" size={18} />
              </button>
            </header>
            <TeacherChat route={route} active={open} />
          </aside>
        </>
      )}
    </>
  )
}
