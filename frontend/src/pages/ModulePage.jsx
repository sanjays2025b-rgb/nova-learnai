import { useEffect, useState } from 'react'
import { api } from '../lib/api'
import { useAsync } from '../lib/useAsync'
import { KIND_LABEL, SPECIAL_LABEL, STATUS_LABEL, TIER_META, dateTime, fileSize, pct, plural } from '../lib/format'
import Icon from '../components/Icon'
import Markdown from '../components/Markdown'
import { Alert, Badge, Button, Card, EmptyState, ErrorState, LinkButton, PageHeader, PageSkeleton, TierBadge } from '../components/ui'

const POLL_MS = 3000

function MaterialItem({ material, defaultOpen }) {
  const [open, setOpen] = useState(defaultOpen)
  const [downloading, setDownloading] = useState(false)
  const [error, setError] = useState(null)
  const isFile = material.kind === 'FILE'

  const download = async () => {
    setDownloading(true)
    setError(null)
    try {
      await api.downloadMaterial(material.id, material.fileName)
    } catch (err) {
      setError(err)
    } finally {
      setDownloading(false)
    }
  }

  return (
    <li className="material">
      <div className="material-head">
        <span className="material-icon" aria-hidden>
          <Icon name={isFile ? 'file' : 'book'} size={18} />
        </span>
        <div className="material-meta">
          <strong>{material.title}</strong>
          <span className="muted small">{isFile ? `${material.fileName} · ${fileSize(material.fileSize)}` : 'Note from your teacher'}</span>
        </div>
        <div className="material-actions">
          {material.content && (
            <Button variant="ghost" size="sm" icon={open ? 'eyeOff' : 'eye'} onClick={() => setOpen((o) => !o)} aria-expanded={open}>
              {open ? 'Hide' : isFile ? 'Read text' : 'Read'}
            </Button>
          )}
          {isFile && (
            <Button variant="secondary" size="sm" icon="download" onClick={download} loading={downloading}>
              Download
            </Button>
          )}
        </div>
      </div>
      {error && <Alert tone="critical" icon="alert">{error.message}</Alert>}
      {open && material.content && (
        <div className="material-body">
          {isFile ? <pre className="material-text">{material.content}</pre> : <Markdown text={material.content} />}
        </div>
      )}
    </li>
  )
}

function PersonalisedNotes({ module: m, onRegenerate, regenerating, regenerateError }) {
  const p = m.personalization
  const tierLabel = TIER_META[m.tier].label

  if (!p) {
    return (
      <Card>
        <EmptyState icon="clock" title="Your teacher hasn't added material to this module yet">
          Your personalised notes are written from your teacher’s material, so they appear once it is uploaded.
        </EmptyState>
      </Card>
    )
  }

  if (p.status === 'PENDING' || p.status === 'GENERATING') {
    return (
      <Card className="pers-card pers-working" aria-live="polite">
        <div className="pers-working-inner">
          <span className="spinner" aria-hidden />
          <div>
            <h2>Writing your notes for the {tierLabel} level</h2>
            <p className="muted">
              The AI is adapting your teacher’s material to your results and weak topics, and preparing your special quiz. This usually
              takes under a minute; this page updates by itself.
            </p>
          </div>
        </div>
      </Card>
    )
  }

  if (p.status === 'FAILED') {
    return (
      <Card className="pers-card">
        <Alert tone="critical" icon="alert" title="Your personalised notes couldn't be written">
          {p.error || 'The AI model did not answer.'}
        </Alert>
        {regenerateError && <Alert tone="critical" icon="alert">{regenerateError.message}</Alert>}
        <p className="muted mt-3">You can still study your teacher’s material below and take the checkpoint quizzes.</p>
        <Button className="mt-3" icon="refresh" onClick={onRegenerate} loading={regenerating} disabled={!m.aiAvailable}>
          Try again
        </Button>
        {!m.aiAvailable && <p className="muted small mt-2">The AI model is offline right now. Ask your teacher to start it.</p>}
      </Card>
    )
  }

  return (
    <Card padded={false} className="pers-card lesson-reader">
      <div className="lesson-reader-head">
        <div className="lesson-tags">
          <Badge tone="info" icon="sparkles">
            Personalised for you
          </Badge>
          <TierBadge tier={p.adaptedForTier} />
          {p.generatedAt && <span className="muted small">Written {dateTime(p.generatedAt)}</span>}
        </div>
        <h2>{m.title}: your notes</h2>
        {p.stale && (
          <Alert tone="warning" icon="refresh">
            {p.adaptedForTier !== m.tier
              ? `These notes were written for the ${TIER_META[p.adaptedForTier].label} level; you are now ${tierLabel}.`
              : 'Your teacher has changed this module’s material since these notes were written.'}{' '}
            Refresh to get an updated version.
          </Alert>
        )}
        {p.error && <Alert tone="warning" icon="alert">{p.error}</Alert>}
      </div>
      <div className="lesson-reader-body">
        <Markdown text={p.content} />
      </div>
      <div className="lesson-reader-foot">
        <span className="muted small">
          Written by AI from your teacher’s material{p.model ? ` (${p.model})` : ''}. If something looks wrong, check the original below.
        </span>
        <Button variant="secondary" size="sm" icon="refresh" onClick={onRegenerate} loading={regenerating} disabled={!m.aiAvailable}>
          Rewrite notes
        </Button>
      </div>
      {regenerateError && (
        <div className="lesson-reader-foot">
          <Alert tone="critical" icon="alert">{regenerateError.message}</Alert>
        </div>
      )}
    </Card>
  )
}

function QuizList({ module: m }) {
  if (m.quizzes.length === 0) {
    const waiting = m.position > 1 && ['PENDING', 'GENERATING'].includes(m.personalization?.status)
    return (
      <EmptyState icon="file" title={waiting ? 'Your special quiz is on its way' : 'No quizzes yet'}>
        {waiting ? 'It is created together with your notes.' : 'Your teacher hasn’t published quizzes for this module yet.'}
      </EmptyState>
    )
  }
  return (
    <ul className="quiz-list">
      {m.quizzes.map((q) => (
        <li key={q.id} className={`quiz-item ${q.submitted ? 'quiz-item-done' : ''}`}>
          <div className="quiz-item-head">
            <Badge tone={q.kind === 'SPECIAL' ? 'good' : 'info'} icon={q.kind === 'SPECIAL' ? 'sparkles' : undefined}>
              {q.kind === 'SPECIAL' ? SPECIAL_LABEL[m.tier] : KIND_LABEL[q.kind]}
            </Badge>
            <span className="muted small">{plural(q.questionCount, 'question')}</span>
          </div>
          <strong className="quiz-item-title">{q.title}</strong>
          {q.kind === 'SPECIAL' && <span className="muted small">Made for you from this module’s material</span>}
          <div className="quiz-item-foot">
            {q.submitted ? (
              <>
                <span className="quiz-score">
                  <Icon name="checkCircle" size={16} /> {pct(q.scorePercent)}
                </span>
                <LinkButton href={`#/attempts/${q.attemptId}`} variant="ghost" size="sm" iconRight="arrowRight">
                  Review
                </LinkButton>
              </>
            ) : (
              <LinkButton href={`#/quizzes/${q.id}`} size="sm" icon="play">
                Start quiz
              </LinkButton>
            )}
          </div>
        </li>
      ))}
    </ul>
  )
}

export default function ModulePage({ courseId, position }) {
  const { data, error, loading, reload, setData } = useAsync(() => api.module(courseId, position), [courseId, position])
  const [regenerating, setRegenerating] = useState(false)
  const [regenerateError, setRegenerateError] = useState(null)
  const working = ['PENDING', 'GENERATING'].includes(data?.personalization?.status)

  // While the AI is writing, refresh quietly until the notes are ready or have failed.
  useEffect(() => {
    if (!working) return undefined
    const timer = setTimeout(() => {
      api.module(courseId, position).then(setData, () => {})
    }, POLL_MS)
    return () => clearTimeout(timer)
  }, [working, data, courseId, position, setData])

  if (loading && !data) return <PageSkeleton />
  if (error)
    return (
      <div className="page">
        <PageHeader back={{ href: `#/courses/${courseId}/path`, label: 'Modules' }} title={`Module ${position}`} />
        <ErrorState error={error} onRetry={reload} />
      </div>
    )

  const m = data
  const personalised = m.position > 1

  const regenerate = async () => {
    setRegenerating(true)
    setRegenerateError(null)
    try {
      const p = await api.regenerateModule(courseId, position)
      setData({ ...m, personalization: p })
    } catch (err) {
      setRegenerateError(err)
    } finally {
      setRegenerating(false)
    }
  }

  const submitted = m.quizzes.filter((q) => q.submitted).length

  return (
    <div className="page">
      <PageHeader
        back={{ href: `#/courses/${courseId}/path`, label: 'Modules' }}
        eyebrow={`Module ${m.position} · ${STATUS_LABEL[m.status]}`}
        title={m.title}
        description={m.summary}
      />

      {!personalised && (
        <Alert tone="info" icon="target" title="Module 1 places you">
          Study your teacher’s material, then take every Module 1 quiz. Your combined score decides your level for Modules 2–5.
        </Alert>
      )}

      <div className="grid grid-module mt-6">
        <div className="lesson-column">
          {personalised && (
            <PersonalisedNotes module={m} onRegenerate={regenerate} regenerating={regenerating} regenerateError={regenerateError} />
          )}

          <Card
            title={personalised ? 'Your teacher’s original material' : 'Study material'}
            subtitle={
              m.materials.length
                ? `${plural(m.materials.length, 'item')} from your teacher`
                : 'Your teacher hasn’t added material to this module yet.'
            }
            className={personalised ? 'mt-4' : ''}
          >
            {m.materials.length > 0 && (
              <ul className="material-list">
                {m.materials.map((mat, i) => (
                  <MaterialItem key={mat.id} material={mat} defaultOpen={!personalised && i === 0 && mat.kind === 'NOTE'} />
                ))}
              </ul>
            )}
          </Card>
        </div>

        <div className="side-column">
          <Card title="Quizzes" subtitle={`${submitted} of ${m.quizzes.length} submitted · each counts once`}>
            <QuizList module={m} />
          </Card>
          {personalised && (
            <Card title="Your level" className="mt-4">
              <TierBadge tier={m.tier} size="lg" />
              <p className="muted small mt-2">{TIER_META[m.tier].description}. It is recalculated after every quiz.</p>
            </Card>
          )}
        </div>
      </div>
    </div>
  )
}
