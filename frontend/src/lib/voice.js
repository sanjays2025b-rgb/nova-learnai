// Voice for the NOVA assistants, using the browser's own speech features (no keys, nothing to install):
// - listening: SpeechRecognition (Chrome, Edge, Safari, Android; not Firefox). In Chrome and Edge the audio is
//   turned into text by the browser maker's online speech service.
// - speaking: speechSynthesis (every modern browser), with the voices installed on the device.
import { useCallback, useEffect, useRef, useState } from 'react'

const READ_ALOUD_KEY = 'capilearn.voice.readAloud'

function recognitionClass() {
  return typeof window === 'undefined' ? null : window.SpeechRecognition || window.webkitSpeechRecognition || null
}

export function voiceSupport() {
  return {
    listen: !!recognitionClass(),
    speak: typeof window !== 'undefined' && 'speechSynthesis' in window && typeof window.SpeechSynthesisUtterance === 'function',
  }
}

/** The language to listen and speak in: the browser's language (e.g. en-IN), or English. */
export function voiceLang() {
  return (typeof navigator !== 'undefined' && navigator.language) || 'en-US'
}

// ---------------------------------------------------------------------------------------------- speech text

/** Turns a Markdown reply into text that sounds natural when read aloud. */
export function toSpeech(markdown) {
  return (markdown || '')
    .replace(/```[\s\S]*?(```|$)/g, ' I have put the code on your screen. ')
    .replace(/\*\((stopped)\)\*/g, '')
    .replace(/`([^`]+)`/g, '$1')
    .replace(/!\[[^\]]*\]\([^)]*\)/g, '')
    .replace(/\[([^\]]+)\]\([^)]*\)/g, '$1')
    .replace(/^\s{0,3}#{1,6}\s+(.*)$/gm, '$1.')
    .replace(/^\s*[-*+]\s+/gm, '')
    .replace(/^\s*(\d+)[.)]\s+/gm, '$1, ')
    .replace(/\|/g, ' ')
    .replace(/^\s*:?-{3,}:?\s*$/gm, '')
    .replace(/(\*\*|__)(.*?)\1/g, '$2')
    .replace(/(^|\s)[*_]([^*_\n]+)[*_](?=\s|[.,!?]|$)/g, '$1$2')
    .replace(/([^.!?:;,\s])\s*\n+/g, '$1. ')
    .replace(/\s+/g, ' ')
    .trim()
}

/** Splits speech into pieces of at most ~180 characters (long utterances get cut off in some browsers). */
export function speechChunks(text, max = 180) {
  const out = []
  for (const sentence of text.split(/(?<=[.!?])\s+/)) {
    let s = sentence.trim()
    while (s.length > max) {
      let cut = s.lastIndexOf(', ', max)
      if (cut < max / 3) cut = s.lastIndexOf(' ', max)
      if (cut < max / 3) cut = max
      out.push(s.slice(0, cut + 1).trim())
      s = s.slice(cut + 1).trim()
    }
    if (s) out.push(s)
  }
  return out
}

/**
 * How much of a reply that is still being written can be spoken now: up to the last finished sentence or
 * paragraph, and never into an unfinished code block.
 */
export function speakableEnd(raw, from) {
  let limit = raw.length
  if ((raw.match(/```/g) || []).length % 2 === 1) limit = raw.lastIndexOf('```')
  const part = raw.slice(from, Math.max(from, limit))
  let end = -1
  const re = /[.!?](?=\s)|\n\s*\n/g
  let m
  while ((m = re.exec(part))) end = m.index + m[0].length
  return end < 0 ? from : from + end
}

function pickVoice(lang) {
  const voices = window.speechSynthesis.getVoices() || []
  const base = lang.split('-')[0]
  const same = voices.filter((v) => v.lang === lang || v.lang?.replace('_', '-') === lang)
  const family = voices.filter((v) => v.lang?.startsWith(base))
  const pool = same.length ? same : family
  return pool.find((v) => /natural|online|google/i.test(v.name)) || pool.find((v) => v.localService) || pool[0] || null
}

// ---------------------------------------------------------------------------------------------- hook

const HEARD_ERRORS = {
  'not-allowed': 'The microphone is blocked. Allow it in the browser (the icon in the address bar) and try again.',
  'service-not-allowed': 'Voice input is turned off in this browser. You can still type.',
  'audio-capture': 'No microphone was found. Plug one in or type instead.',
  network: 'Voice input needs an internet connection. You can still type.',
  'language-not-supported': 'Voice input does not support your browser language. You can still type.',
}

/**
 * One voice conversation with an assistant.
 *
 * - talk(): hands-free mode. Listens; each thing the user says goes to onHeard(text). The reply is spoken
 *   (with reply.feed / reply.finish), then it listens again, until stop(), "stop", or silence.
 * - readAloud: also speak replies to typed messages.
 */
export function useVoice({ onHeard }) {
  const support = voiceSupport()
  const [mode, setMode] = useState('off') // off | listening | thinking | speaking
  const [interim, setInterim] = useState('')
  const [error, setError] = useState(null)
  const [readAloud, setReadAloudState] = useState(() => {
    try {
      return localStorage.getItem(READ_ALOUD_KEY) === '1'
    } catch {
      return false
    }
  })
  const talking = useRef(false)
  const recognition = useRef(null)
  const pending = useRef(0)
  const finished = useRef(true)
  const onHeardRef = useRef(onHeard)
  useEffect(() => {
    onHeardRef.current = onHeard
  }, [onHeard])

  const setReadAloud = (on) => {
    setReadAloudState(on)
    try {
      localStorage.setItem(READ_ALOUD_KEY, on ? '1' : '0')
    } catch {
      // storage unavailable: the setting lasts for this page only
    }
    if (!on && !talking.current && support.speak) window.speechSynthesis.cancel()
  }

  const stopListening = () => {
    const rec = recognition.current
    recognition.current = null
    if (rec) {
      rec.onresult = rec.onerror = rec.onend = null
      try {
        rec.abort()
      } catch {
        // already stopped
      }
    }
  }

  const listen = useCallback(() => {
    const Recognition = recognitionClass()
    if (!Recognition || !talking.current) return
    stopListening()
    const rec = new Recognition()
    recognition.current = rec
    rec.lang = voiceLang()
    rec.interimResults = true
    rec.continuous = false
    rec.maxAlternatives = 1
    let heard = ''
    rec.onresult = (e) => {
      let finalText = ''
      let partial = ''
      for (let i = 0; i < e.results.length; i++) {
        const r = e.results[i]
        if (r.isFinal) finalText += r[0].transcript
        else partial += r[0].transcript
      }
      setInterim((finalText + partial).trim())
      if (finalText.trim()) heard = finalText.trim()
    }
    rec.onerror = (e) => {
      if (e.error === 'aborted') return
      if (e.error === 'no-speech') {
        heard = ''
        return
      }
      setError(HEARD_ERRORS[e.error] || `Voice input stopped (${e.error}). You can still type.`)
      talking.current = false
    }
    rec.onend = () => {
      if (recognition.current !== rec) return
      recognition.current = null
      setInterim('')
      if (!talking.current) {
        setMode('off')
        return
      }
      if (!heard) {
        // Nothing said: end hands-free mode rather than listening forever.
        talking.current = false
        setMode('off')
        return
      }
      setMode('thinking')
      onHeardRef.current?.(heard)
    }
    setMode('listening')
    try {
      rec.start()
    } catch {
      setError('Could not start the microphone. Try again.')
      talking.current = false
      setMode('off')
    }
  }, [])

  const afterSpeech = useCallback(() => {
    if (pending.current > 0 || !finished.current) return
    if (talking.current) listen()
    else setMode('off')
  }, [listen])

  const enqueue = useCallback(
    (text) => {
      if (!support.speak) return
      for (const chunk of speechChunks(text)) {
        const u = new window.SpeechSynthesisUtterance(chunk)
        u.lang = voiceLang()
        const v = pickVoice(u.lang)
        if (v) u.voice = v
        pending.current += 1
        const done = () => {
          pending.current = Math.max(0, pending.current - 1)
          afterSpeech()
        }
        u.onend = done
        u.onerror = done
        window.speechSynthesis.speak(u)
      }
    },
    [support.speak, afterSpeech],
  )

  /** Speaks a reply while it is being written. Returns null when nothing should be spoken. */
  const reply = useCallback(
    ({ force = false } = {}) => {
      if (!support.speak || !(talking.current || readAloud || force)) return null
      let spoken = 0
      finished.current = false
      if (talking.current) setMode('speaking')
      return {
        feed(raw) {
          const end = speakableEnd(raw, spoken)
          if (end > spoken) {
            const text = toSpeech(raw.slice(spoken, end))
            spoken = end
            if (text) {
              if (talking.current) setMode('speaking')
              enqueue(text)
            }
          }
        },
        finish(raw) {
          const text = toSpeech((raw || '').slice(spoken))
          spoken = (raw || '').length
          if (text) enqueue(text)
          finished.current = true
          afterSpeech()
        },
      }
    },
    [support.speak, readAloud, enqueue, afterSpeech],
  )

  /** Says a short message (e.g. practice feedback), then carries on listening in hands-free mode. */
  const say = useCallback(
    (text, { force = false } = {}) => {
      const r = reply({ force })
      if (r) r.finish(text)
      else if (talking.current) listen()
    },
    [reply, listen],
  )

  const talk = () => {
    if (!support.listen) return
    setError(null)
    if (support.speak) window.speechSynthesis.cancel()
    pending.current = 0
    finished.current = true
    talking.current = true
    listen()
  }

  const stop = () => {
    talking.current = false
    stopListening()
    if (support.speak) window.speechSynthesis.cancel()
    pending.current = 0
    finished.current = true
    setInterim('')
    setMode('off')
  }

  /** Quiet the voice without leaving hands-free mode's state (e.g. the user started typing). */
  const hush = () => {
    if (support.speak) window.speechSynthesis.cancel()
    pending.current = 0
  }

  useEffect(
    () => () => {
      talking.current = false
      stopListening()
      if (voiceSupport().speak) window.speechSynthesis.cancel()
    },
    [],
  )

  return {
    support,
    mode,
    talking: mode !== 'off',
    isTalking: () => talking.current,
    interim,
    error,
    clearError: () => setError(null),
    readAloud,
    setReadAloud,
    talk,
    stop,
    hush,
    reply,
    say,
    thinking: () => talking.current && setMode('thinking'),
  }
}
