import { useCallback, useEffect, useRef, useState } from 'react'
import { api } from '../lib/api'
import Icon from './Icon'
import Markdown from './Markdown'
import { MicButton, ReadAloudToggle, VoiceStatus } from './Voice'
import { useVoice } from '../lib/voice'
import { parseCommand, practiceSpeech } from '../lib/voiceCommands'
import { Alert, Badge, Button } from './ui'

const LETTERS = 'ABCDEF'
const TUTOR_KEY = 'capilearn.chat.tutor'
const convKey = (courseId) => `capilearn.chat.${courseId}`

function store(key, value) {
  try {
    if (value === null) localStorage.removeItem(key)
    else localStorage.setItem(key, value)
  } catch {
    // storage unavailable: the setting lasts for this page only
  }
}

function read(key) {
  try {
    return localStorage.getItem(key)
  } catch {
    return null
  }
}

function newId() {
  if (window.crypto?.randomUUID) return window.crypto.randomUUID()
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0
    return (c === 'x' ? r : (r & 0x3) | 0x8).toString(16)
  })
}

function suggestionsFor(context) {
  const list = []
  if (context?.modulePosition) list.push({ icon: 'book', text: `Explain Module ${context.modulePosition} simply` })
  if (context?.quizId) list.push({ icon: 'bulb', text: 'Give me a hint for this kind of question' })
  list.push({ icon: 'target', text: 'What are my weak topics?' })
  list.push({ icon: 'xCircle', text: 'Explain my most recent mistakes' })
  list.push({ icon: 'compass', text: 'Make me a study plan for this week' })
  return list.slice(0, 4)
}

function PracticeCard({ message, onAnswered, onAsk, onAnother, busy }) {
  const p = message.practice
  const [choosing, setChoosing] = useState(null)
  const [error, setError] = useState(null)
  if (!p) return <p className="muted">This practice question could not be loaded.</p>
  const answered = p.answeredIndex !== null && p.answeredIndex !== undefined

  const choose = async (index) => {
    setChoosing(index)
    setError(null)
    try {
      const result = await api.answerPractice(message.id, index)
      onAnswered(result.message)
    } catch (err) {
      setError(err)
    } finally {
      setChoosing(null)
    }
  }

  return (
    <div className="practice">
      <div className="practice-tags">
        <Badge tone="info" icon="play">
          Practice
        </Badge>
        <span className="muted small">
          {p.topic} · {p.difficulty?.toLowerCase()} · doesn’t count toward your marks
        </span>
      </div>
      <p className="practice-question">{p.prompt}</p>
      <div className="practice-options" role="group" aria-label="Answer options">
        {p.options.map((option, i) => {
          let state = ''
          if (answered && i === p.correctIndex) state = 'practice-option-right'
          else if (answered && i === p.answeredIndex) state = 'practice-option-wrong'
          return (
            <button
              key={i}
              type="button"
              className={`practice-option ${state}`}
              disabled={answered || choosing !== null}
              onClick={() => choose(i)}
              aria-pressed={answered && i === p.answeredIndex}
            >
              <span className="practice-letter">{choosing === i ? <span className="spinner spinner-sm" aria-hidden /> : LETTERS[i]}</span>
              <span>{option}</span>
              {answered && i === p.correctIndex && <Icon name="checkCircle" size={16} className="practice-mark" />}
              {answered && i === p.answeredIndex && i !== p.correctIndex && <Icon name="xCircle" size={16} className="practice-mark" />}
            </button>
          )
        })}
      </div>
      {error && <Alert tone="critical" icon="alert">{error.message}</Alert>}
      {answered && (
        <div className={`practice-feedback ${p.correct ? 'practice-feedback-right' : 'practice-feedback-wrong'}`}>
          <strong>{p.correct ? 'Correct!' : `Not quite. The answer is ${LETTERS[p.correctIndex]}.`}</strong>
          {p.explanation && <p>{p.explanation}</p>}
          <div className="practice-actions">
            <Button size="sm" icon="play" onClick={onAnother} disabled={busy}>
              Another question
            </Button>
            {!p.correct && (
              <Button
                size="sm"
                variant="secondary"
                icon="sparkles"
                disabled={busy}
                onClick={() =>
                  onAsk(`I chose ${LETTERS[p.answeredIndex]} for the practice question "${p.prompt}". Can you explain why ${LETTERS[p.correctIndex]} is right?`)
                }
              >
                Explain it to me
              </Button>
            )}
          </div>
        </div>
      )}
    </div>
  )
}

function ChatMessage({ m, onAnswered, onAsk, onAnother, busy }) {
  const mine = m.role === 'USER'
  return (
    <li className={`msg ${mine ? 'msg-user' : 'msg-assistant'}`}>
      {!mine && (
        <span className="msg-avatar" aria-hidden>
          <Icon name="sparkles" size={16} />
        </span>
      )}
      <div className={`msg-bubble ${m.kind === 'PRACTICE' ? 'msg-bubble-practice' : ''}`}>
        {mine ? (
          <p className="msg-text">{m.content}</p>
        ) : m.kind === 'PRACTICE' ? (
          <PracticeCard message={m} onAnswered={onAnswered} onAsk={onAsk} onAnother={onAnother} busy={busy} />
        ) : (
          <>
            <Markdown text={m.content || ''} />
            {m.streaming && <span className="caret" aria-hidden />}
          </>
        )}
      </div>
    </li>
  )
}

/**
 * The interactive study chat. Remembers the conversation per course (shared by the floating bubble
 * and the full page), streams replies as they are written, and can ask practice questions.
 *
 * @param context {modulePosition?, quizId?} what the student has open, so answers use that material
 */
export default function ChatPanel({ courseId, context, compact = false, contextLabel, autoAction = null, active = true }) {
  const [conversationId, setConversationId] = useState(() => read(convKey(courseId)))
  const [messages, setMessages] = useState([])
  const [status, setStatus] = useState({ loading: true, ai: null, detail: null, model: null, error: null })
  const [input, setInput] = useState('')
  const [busy, setBusy] = useState(null) // 'chat' | 'practice'
  const [error, setError] = useState(null)
  const [tutor, setTutor] = useState(() => read(TUTOR_KEY) === '1')
  const abortRef = useRef(null)
  const threadRef = useRef(null)
  const inputRef = useRef(null)
  const voice = useVoice({ onHeard: (text) => heard(text) })

  // Only the newest load may update the chat, so a slow, older response can never
  // overwrite messages that were added after it was requested.
  const loadSeq = useRef(0)
  const load = useCallback(
    async (id, quiet = false) => {
      const seq = ++loadSeq.current
      if (!quiet) setStatus((s) => ({ ...s, loading: true, error: null }))
      try {
        const data = await api.conversation(courseId, id)
        if (seq !== loadSeq.current) return
        setConversationId(data.conversationId)
        store(convKey(courseId), data.conversationId)
        setMessages(data.messages)
        setStatus({ loading: false, ai: data.aiAvailable, detail: data.aiDetail, model: data.model, error: null })
      } catch (err) {
        if (seq !== loadSeq.current) return
        setStatus({ loading: false, ai: null, detail: null, model: null, error: err })
      }
    },
    [courseId],
  )

  useEffect(() => {
    load(read(convKey(courseId)))
    return () => {
      loadSeq.current += 1
      abortRef.current?.abort()
    }
  }, [courseId, load])

  // A panel kept open in the background (the drawer) catches up when it is shown again,
  // e.g. after the student chatted or started a new chat on the full page.
  const wasActive = useRef(active)
  useEffect(() => {
    if (active && !wasActive.current && !busy) load(read(convKey(courseId)), true)
    wasActive.current = active
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [active])

  // Closing the drawer ends a voice conversation.
  useEffect(() => {
    if (!active) voice.stop()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [active])

  // Keep the newest message in view while a reply is being written.
  useEffect(() => {
    const el = threadRef.current
    if (el) el.scrollTop = el.scrollHeight
  }, [messages, busy])

  const send = async (text, { spoken = false } = {}) => {
    const message = (text ?? input).trim()
    if (!message || busy) {
      if (spoken) voice.say('I am still answering. Ask me again in a moment.')
      return
    }
    loadSeq.current += 1
    setInput('')
    setError(null)
    setBusy('chat')
    const tempUser = { id: `u-${Date.now()}`, role: 'USER', kind: 'TEXT', content: message }
    const tempReply = { id: `a-${Date.now()}`, role: 'ASSISTANT', kind: 'TEXT', content: '', streaming: true }
    setMessages((list) => [...list, tempUser, tempReply])
    const controller = new AbortController()
    abortRef.current = controller
    const patchReply = (fn) => setMessages((list) => list.map((m) => (m.id === tempReply.id ? fn(m) : m)))
    let started = false
    let written = ''
    let failed = null
    let aborted = false
    const speaker = voice.reply()
    try {
      await api.streamChat(
        { courseId, conversationId, message, tutorMode: tutor, context: context || null, voice: spoken || voice.isTalking() },
        {
          onStart: (data) => {
            started = true
            setConversationId(data.conversationId)
            store(convKey(courseId), data.conversationId)
            setMessages((list) => list.map((m) => (m.id === tempUser.id ? data.userMessage : m)))
          },
          onDelta: (delta) => {
            written += delta
            speaker?.feed(written)
            patchReply((m) => ({ ...m, content: m.content + delta }))
          },
          onDone: (saved) => {
            if (!written) written = saved.content || ''
            setMessages((list) => list.map((m) => (m.id === tempReply.id ? saved : m)))
          },
          onError: (err) => {
            failed = err
            setError(err)
            patchReply((m) => ({ ...m, streaming: false }))
          },
        },
        controller.signal,
      )
    } catch (err) {
      if (err?.name === 'AbortError') {
        aborted = true
        patchReply((m) => ({ ...m, streaming: false, content: m.content ? `${m.content}\n\n*(stopped)*` : '*(stopped)*' }))
      } else {
        failed = err
        setError(err)
        if (!started) {
          // Nothing was saved: take the message back so it can be sent again.
          setMessages((list) => list.filter((m) => m.id !== tempReply.id && m.id !== tempUser.id))
          setInput(message)
        }
        if (err.code === 'AI_UNAVAILABLE' && !started) setStatus((s) => ({ ...s, ai: false, detail: err.message }))
      }
    } finally {
      setMessages((list) => list.filter((m) => !(m.id === tempReply.id && !m.content)).map((m) => (m.streaming ? { ...m, streaming: false } : m)))
      abortRef.current = null
      setBusy(null)
      if (aborted) {
        voice.hush()
        speaker?.finish('')
      } else if (speaker) speaker.finish(failed && !written ? failed.message : written)
      else if (failed && voice.isTalking()) voice.say(failed.message)
      if (!voice.isTalking()) inputRef.current?.focus()
    }
  }

  const practice = async (topicId = null) => {
    if (busy) return
    loadSeq.current += 1
    setBusy('practice')
    setError(null)
    try {
      const msg = await api.practice({ courseId, conversationId, topicId: typeof topicId === 'number' ? topicId : null, context: context || null })
      setMessages((list) => [...list, msg])
      if (msg.practice && (voice.isTalking() || voice.readAloud)) voice.say(practiceSpeech(msg.practice))
    } catch (err) {
      setError(err)
      if (voice.isTalking()) voice.say(err.message)
    } finally {
      setBusy(null)
    }
  }

  const stop = () => abortRef.current?.abort()

  const lastPractice = [...messages].reverse().find((m) => m.kind === 'PRACTICE')
  const pendingPractice =
    lastPractice && messages.at(-1)?.id === lastPractice.id && lastPractice.practice && lastPractice.practice.answeredIndex == null
      ? lastPractice
      : null

  const answerByVoice = async (index) => {
    const p = pendingPractice.practice
    if (index >= p.options.length) {
      voice.say(`There are only ${p.options.length} options. Say A to ${'ABCD'[p.options.length - 1]}.`)
      return
    }
    try {
      const result = await api.answerPractice(pendingPractice.id, index)
      replaceMessage(result.message)
      const r = result.message.practice
      const verdict = r.correct ? 'Correct, well done!' : `Not quite. The answer is ${'ABCD'[r.correctIndex]}.`
      voice.say(`${verdict} ${r.explanation || ''} Say "quiz me" for another one.`)
    } catch (err) {
      setError(err)
      voice.say(err.message)
    }
  }

  /** Something the student said in a voice conversation. */
  const heard = (text) => {
    const cmd = parseCommand(text, 'student', { courseId, practicePending: !!pendingPractice })
    if (!cmd) return send(text, { spoken: true })
    if (cmd.type === 'stop') return voice.stop()
    if (cmd.type === 'practice') return practice()
    if (cmd.type === 'answer') return answerByVoice(cmd.index)
    if (cmd.type === 'newChat') {
      newChat()
      return voice.say('Okay, a new chat. What would you like to talk about?')
    }
    if (cmd.type === 'navigate') {
      voice.say(cmd.say)
      window.location.hash = cmd.href.slice(1)
    }
  }

  // Run a requested action (from a "Explain it" / "Practise" button elsewhere) once the chat has loaded.
  const ranAction = useRef(null)
  useEffect(() => {
    if (!autoAction || status.loading || status.ai !== true || ranAction.current === autoAction.key) return
    ranAction.current = autoAction.key
    if (autoAction.kind === 'practice') practice(autoAction.topicId)
    else send(autoAction.text)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [autoAction, status.loading, status.ai])

  const newChat = () => {
    if (busy) return
    const id = newId()
    setConversationId(id)
    store(convKey(courseId), id)
    setMessages([])
    setError(null)
    inputRef.current?.focus()
  }

  const toggleTutor = () => {
    setTutor((t) => {
      store(TUTOR_KEY, t ? '0' : '1')
      return !t
    })
  }

  const onKeyDown = (e) => {
    if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {
      e.preventDefault()
      send()
    }
  }

  const replaceMessage = (updated) => setMessages((list) => list.map((m) => (m.id === updated.id ? updated : m)))
  const offline = status.ai === false
  const empty = !status.loading && messages.length === 0

  return (
    <div className={`chatpanel ${compact ? 'chatpanel-compact' : ''}`}>
      <div className="chatpanel-bar">
        <div className="chatpanel-context">
          {contextLabel && (
            <span className="context-chip" title="The assistant uses the material from what you have open">
              <Icon name="book" size={12} /> {contextLabel}
            </span>
          )}
          {status.ai && status.model && !compact && <span className="muted small">AI model: {status.model}</span>}
        </div>
        <div className="chatpanel-tools">
          <button
            type="button"
            className={`toggle ${tutor ? 'toggle-on' : ''}`}
            role="switch"
            aria-checked={tutor}
            onClick={toggleTutor}
            title="Hints first: the assistant guides you step by step instead of giving the answer straight away"
          >
            <span className="toggle-track" aria-hidden>
              <span className="toggle-thumb" />
            </span>
            Hints first
          </button>
          <ReadAloudToggle voice={voice} />
          <button type="button" className="icon-button" onClick={newChat} disabled={!!busy} title="New chat" aria-label="Start a new chat">
            <Icon name="plus" size={18} />
          </button>
        </div>
      </div>

      <ul className="chat-thread" ref={threadRef} aria-live="polite">
        {status.loading && (
          <li className="chat-loading">
            <span className="spinner" aria-hidden /> Loading your chat…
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
            <h3>Hi! I’m your study assistant.</h3>
            <p className="muted">
              Ask me anything about your course. I know your marks and weak topics{context ? ' and what you have open' : ''}, and I can quiz
              you too.
            </p>
            <div className="chat-suggestions">
              {suggestionsFor(context).map((s) => (
                <button key={s.text} type="button" className="suggestion" onClick={() => send(s.text)} disabled={offline || !!busy}>
                  <Icon name={s.icon} size={14} /> {s.text}
                </button>
              ))}
              <button type="button" className="suggestion suggestion-accent" onClick={() => practice()} disabled={offline || !!busy}>
                <Icon name="play" size={14} /> Quiz me
              </button>
            </div>
          </li>
        )}
        {messages.map((m) => (
          <ChatMessage key={m.id} m={m} onAnswered={replaceMessage} onAsk={send} onAnother={() => practice()} busy={!!busy} />
        ))}
        {busy === 'practice' && (
          <li className="msg msg-assistant">
            <span className="msg-avatar" aria-hidden>
              <Icon name="sparkles" size={16} />
            </span>
            <div className="msg-bubble msg-typing">
              <span />
              <span />
              <span />
              <span className="sr-only">Writing a practice question</span>
            </div>
          </li>
        )}
        {busy === 'chat' && messages.at(-1)?.streaming && !messages.at(-1)?.content && (
          <li className="chat-hint muted small">Thinking… the first words can take a few seconds.</li>
        )}
      </ul>

      {(error || offline) && (
        <div className="chat-error">
          <Alert tone={offline ? 'warning' : 'critical'} icon="alert" title={offline ? 'The AI assistant is offline' : null}>
            {offline ? status.detail || 'Ask your teacher to start the AI model (Ollama).' : error.message}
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
          placeholder={offline ? 'The assistant is offline' : context?.quizId ? 'Ask for a hint…' : compact ? 'Ask a question…' : 'Ask a question… (Enter to send)'}
          value={input}
          maxLength={2000}
          onChange={(e) => setInput(e.target.value)}
          onKeyDown={onKeyDown}
          disabled={offline || status.loading}
          aria-label="Message the study assistant"
        />
        {!empty && (
          <Button type="button" variant="secondary" icon="play" onClick={() => practice()} disabled={offline || !!busy} title="Ask me a practice question">
            {compact ? '' : 'Quiz me'}
          </Button>
        )}
        <MicButton voice={voice} disabled={offline || status.loading} compact={compact} />
        {busy === 'chat' ? (
          <Button type="button" variant="secondary" icon="x" onClick={stop}>
            Stop
          </Button>
        ) : (
          <Button type="submit" icon="arrowRight" disabled={!input.trim() || offline || !!busy} aria-label="Send">
            {compact ? '' : 'Send'}
          </Button>
        )}
      </form>
      {context?.quizId && <p className="chat-footnote muted small">You have a quiz open, so I’ll give hints, not answers.</p>}
    </div>
  )
}
