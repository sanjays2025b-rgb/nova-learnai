import Icon from './Icon'

/** Speaker button: read replies to typed messages aloud. Hidden where the browser cannot speak. */
export function ReadAloudToggle({ voice }) {
  if (!voice.support.speak) return null
  const on = voice.readAloud
  return (
    <button
      type="button"
      className={`icon-button ${on ? 'icon-button-on' : ''}`}
      onClick={() => voice.setReadAloud(!on)}
      aria-pressed={on}
      aria-label={on ? 'Stop reading replies aloud' : 'Read replies aloud'}
      title={on ? 'Replies are read aloud (click to turn off)' : 'Read replies aloud'}
    >
      <Icon name={on ? 'volume' : 'volumeOff'} size={18} />
    </button>
  )
}

/** Microphone button: start or end a spoken conversation. Hidden where the browser cannot listen. */
export function MicButton({ voice, disabled, compact }) {
  if (!voice.support.listen) return null
  const active = voice.talking
  return (
    <button
      type="button"
      className={`btn btn-md ${active ? "btn-danger" : "btn-secondary"} mic-button ${active ? 'mic-button-on' : ''}`}
      onClick={() => (active ? voice.stop() : voice.talk())}
      disabled={disabled && !active}
      aria-pressed={active}
      aria-label={active ? 'Stop talking to NOVA' : 'Talk to NOVA'}
      title={
        active
          ? 'Stop the voice conversation'
          : 'Talk to NOVA: speak your question and hear the answer. Your browser turns speech into text (Chrome and Edge use their online speech service).'
      }
    >
      <Icon name={active ? 'square' : 'mic'} size={16} />
      {!compact && <span>{active ? 'Stop' : 'Talk'}</span>}
    </button>
  )
}

const LABELS = {
  listening: 'Listening… speak now',
  thinking: 'Thinking…',
  speaking: 'Speaking… (tap Stop, or wait and ask your next question)',
}

/** Status strip above the message box while a voice conversation runs, and any microphone error. */
export function VoiceStatus({ voice }) {
  if (voice.error) {
    return (
      <div className="voice-status voice-status-error" role="alert">
        <Icon name="alert" size={16} />
        <span>{voice.error}</span>
        <button type="button" className="icon-button" onClick={voice.clearError} aria-label="Dismiss">
          <Icon name="x" size={16} />
        </button>
      </div>
    )
  }
  if (!voice.talking) return null
  return (
    <div className={`voice-status voice-status-${voice.mode}`} role="status" aria-live="polite">
      <span className="voice-wave" aria-hidden>
        <span />
        <span />
        <span />
        <span />
      </span>
      <div className="voice-status-text">
        <strong>{LABELS[voice.mode]}</strong>
        {voice.interim && <span className="voice-interim">“{voice.interim}”</span>}
        {voice.mode === 'listening' && !voice.interim && (
          <span className="muted small">Try “quiz me”, “open my weak topics” or any question. Say “stop” to finish.</span>
        )}
      </div>
      <button type="button" className="btn btn-secondary btn-sm" onClick={voice.stop}>
        <Icon name="square" size={14} /> Stop
      </button>
    </div>
  )
}
