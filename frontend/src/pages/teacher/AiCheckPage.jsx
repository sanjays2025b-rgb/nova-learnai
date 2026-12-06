import { useEffect, useState } from 'react'
import { api } from '../../lib/api'
import { useAsync } from '../../lib/useAsync'
import { dateTime } from '../../lib/format'
import Icon from '../../components/Icon'
import { Alert, Badge, Button, Card, ErrorState, PageHeader, PageSkeleton } from '../../components/ui'

const POLL_MS = 2000

function gb(bytes) {
  return bytes ? `${(bytes / 1e9).toFixed(1)} GB` : null
}

function report(run) {
  const lines = [`# N.O.V.A. LearnAI AI check`, '', `Started ${run.startedAt}${run.finishedAt ? `, finished ${run.finishedAt}` : ''}`, '']
  if (run.recommendation) lines.push(`**Recommended:** ${run.recommendation}`, '')
  for (const m of run.models) {
    lines.push(`## ${m.model}${m.parameterSize ? ` (${m.parameterSize})` : ''}`, '')
    if (m.error) lines.push(`Could not run: ${m.error}`, '')
    lines.push(`Passed ${m.passed} of ${m.total} · average ${m.averageSeconds ?? '–'} s per task · loading ${m.loadSeconds ?? '–'} s`, '')
    for (const t of m.tasks) {
      lines.push(`- ${t.passed ? 'PASS' : 'FAIL'} ${t.label} (${t.seconds} s)${t.problems.length ? `: ${t.problems.join(' ')}` : ''}`)
    }
    lines.push('')
  }
  return lines.join('\n')
}

function downloadReport(run) {
  const blob = new Blob([report(run)], { type: 'text/markdown;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `ai-check-${(run.finishedAt || run.startedAt).slice(0, 10)}.md`
  document.body.appendChild(a)
  a.click()
  a.remove()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

function ModelResult({ m, recommended }) {
  const running = m.status === 'RUNNING'
  return (
    <article className={`ai-model ${recommended ? 'ai-model-best' : ''}`}>
      <header className="ai-model-head">
        <div>
          <h3>
            {m.model} {recommended && <Badge tone="good" icon="target">Recommended</Badge>}
          </h3>
          <span className="muted small">
            {m.parameterSize ? `${m.parameterSize} parameters · ` : ''}
            {m.status === 'WAITING' ? 'Waiting' : m.status === 'FAILED' ? 'Could not run' : `loaded in ${m.loadSeconds ?? '…'} s`}
          </span>
        </div>
        {m.status !== 'WAITING' && !m.error && (
          <div className="ai-model-score">
            <strong>
              {m.passed}/{m.total}
            </strong>
            <span className="muted small">{m.averageSeconds != null ? `${m.averageSeconds} s per task` : running ? 'running…' : ''}</span>
          </div>
        )}
      </header>
      {m.error && <Alert tone="critical" icon="alert">{m.error}</Alert>}
      {m.tasks.length > 0 && (
        <ul className="ai-tasks">
          {m.tasks.map((t) => (
            <li key={t.task} className={t.passed ? 'ai-task-pass' : 'ai-task-fail'}>
              <span className="ai-task-mark" aria-hidden>
                <Icon name={t.passed ? 'check' : 'x'} size={13} strokeWidth={2.6} />
              </span>
              <div className="ai-task-body">
                <div className="ai-task-line">
                  <span>
                    {t.label}
                    <span className="sr-only">{t.passed ? ': passed' : ': failed'}</span>
                  </span>
                  <span className="muted small num">{t.seconds} s</span>
                </div>
                {t.problems.length > 0 && <span className="ai-task-problems">{t.problems.join(' ')}</span>}
                {t.sample && (
                  <details>
                    <summary>Read the answer</summary>
                    <pre className="ai-sample">{t.sample}</pre>
                  </details>
                )}
              </div>
            </li>
          ))}
          {running && m.tasks.length < m.total && (
            <li className="ai-task-next muted small">
              <span className="spinner-dot" aria-hidden /> Task {m.tasks.length + 1} of {m.total}…
            </li>
          )}
        </ul>
      )}
    </article>
  )
}

export default function AiCheckPage() {
  const { data, error, loading, reload } = useAsync(() => api.teacher.aiCheck(), [])
  const [selected, setSelected] = useState(null)
  const [run, setRun] = useState(null)
  const [starting, setStarting] = useState(false)
  const [startError, setStartError] = useState(null)

  const current = run || data?.lastRun || null
  const running = current?.status === 'RUNNING'

  useEffect(() => {
    if (!running) return undefined
    const timer = setInterval(async () => {
      try {
        setRun(await api.teacher.aiCheckRun(current.id))
      } catch {
        // Keep showing the last state; the next poll retries.
      }
    }, POLL_MS)
    return () => clearInterval(timer)
  }, [running, current?.id])

  if (loading && !data) return <PageSkeleton />
  if (error) return <ErrorState error={error} onRetry={reload} />

  const models = data.models
  const chosen = selected ?? models.map((m) => m.name)
  const toggle = (name) => setSelected(chosen.includes(name) ? chosen.filter((n) => n !== name) : [...chosen, name])

  const start = async () => {
    setStarting(true)
    setStartError(null)
    try {
      setRun(await api.teacher.startAiCheck(chosen))
    } catch (err) {
      setStartError(err)
    } finally {
      setStarting(false)
    }
  }

  const recommended = current?.status === 'DONE' ? current.recommendedModel : null

  return (
    <div className="page page-wide">
      <PageHeader
        eyebrow="Teacher portal"
        title="AI check"
        description="Runs your AI models through N.O.V.A. LearnAI's real tasks, times them and scores the answers, so you can pick the model that is fast enough and good enough."
      />

      <div className="grid grid-2">
        <Card title="Current setup">
          <dl className="ai-setup">
            <div>
              <dt>AI</dt>
              <dd>{data.available ? <Badge tone="good" icon="check">Connected</Badge> : <Badge tone="critical" icon="alert">Not available</Badge>}</dd>
            </div>
            <div>
              <dt>Model in use</dt>
              <dd>{data.currentModel || '—'}</dd>
            </div>
            <div>
              <dt>Runs on</dt>
              <dd>{data.provider === 'ollama' ? 'This computer (Ollama)' : data.provider === 'groq' ? 'Groq (hosted)' : data.provider || '—'}</dd>
            </div>
            <div>
              <dt>AI jobs at once</dt>
              <dd>{data.parallelJobs}</dd>
            </div>
          </dl>
          {!data.available && <p className="muted small mt-3">{data.detail}</p>}
          <p className="muted small mt-3">
            Students' next module is now prepared as soon as they finish a quiz, and {data.parallelJobs} AI jobs run side by side.
            A check takes a few minutes per model and slows other AI work while it runs, so run it when students aren't busy.
          </p>
        </Card>

        <Card title="Models to check" subtitle={data.provider === 'ollama' ? 'Every model installed in Ollama on this computer' : 'Models your AI service offers (configured ones first)'}>
          {models.length === 0 ? (
            <p className="muted">
              {data.provider === 'ollama' ? 'No models found. Install one with: ollama pull qwen3:4b' : 'No models found. Check the AI settings on the server.'}
            </p>
          ) : (
            <ul className="ai-choose">
              {models.map((m) => (
                <li key={m.name}>
                  <label>
                    <input type="checkbox" checked={chosen.includes(m.name)} onChange={() => toggle(m.name)} disabled={running} />
                    <strong>{m.name}</strong>
                    <span className="muted small">{[m.parameterSize, gb(m.sizeBytes)].filter(Boolean).join(' · ')}</span>
                    {m.name === data.currentModel && <Badge>in use</Badge>}
                  </label>
                </li>
              ))}
            </ul>
          )}
          <div className="mt-4">
            <Button icon="play" onClick={start} loading={starting} disabled={running || starting || !chosen.length || !data.available}>
              {running ? 'Check running…' : `Check ${chosen.length === 1 ? '1 model' : `${chosen.length} models`}`}
            </Button>
          </div>
          {startError && (
            <div className="mt-3">
              <Alert tone="critical" icon="alert">
                {startError.message}
              </Alert>
            </div>
          )}
        </Card>
      </div>

      {current && (
        <Card
          className="mt-6"
          title={running ? 'Checking…' : 'Results'}
          subtitle={`Started ${dateTime(current.startedAt)}${current.finishedAt ? ` · finished ${dateTime(current.finishedAt)}` : ''}`}
          action={
            current.status === 'DONE' && (
              <Button variant="secondary" size="sm" icon="download" onClick={() => downloadReport(current)}>
                Download report
              </Button>
            )
          }
        >
          {current.recommendation && (
            <Alert tone="info" icon="target" title={`Recommended: ${current.recommendedModel}`}>
              {current.recommendation}{' '}
              {current.recommendedModel === data.currentModel ? (
                "You're already using it."
              ) : data.provider === 'ollama' ? (
                <>
                  To use it, open <code>start-capilearnai.ps1</code>, set <code>$OllamaModel = '{current.recommendedModel}'</code> near
                  the top, and start N.O.V.A. LearnAI again.
                </>
              ) : (
                <>
                  To use it on the server, put it first in <code>OPENAI_MODELS</code> in <code>/etc/nova/nova.env</code> (for example{' '}
                  <code>OPENAI_MODELS={current.recommendedModel}</code>), then run <code>sudo bash /opt/nova/app/server/deploy.sh</code>.
                </>
              )}
            </Alert>
          )}
          <div className="ai-models mt-4">
            {current.models.map((m) => (
              <ModelResult key={m.model} m={m} recommended={m.model === recommended} />
            ))}
          </div>
          <p className="muted small mt-4">
            The checks are automatic and simple (e.g. "did it refuse a maths question?", "did it give away a quiz answer?"). Open
            "Read the answer" to judge the quality yourself.
          </p>
        </Card>
      )}
    </div>
  )
}
