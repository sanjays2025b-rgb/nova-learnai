import { useMemo, useRef, useState } from 'react'
import { KIND_LABEL, MASTERY_META, pct, shortDate } from '../lib/format'
import { MasteryBadge } from './ui'

/** Circular progress meter for a single headline percentage. */
export function ProgressRing({ value = 0, size = 120, stroke = 10, label, sublabel }) {
  const radius = (size - stroke) / 2
  const circumference = 2 * Math.PI * radius
  const clamped = Math.max(0, Math.min(100, Number(value) || 0))
  return (
    <div className="ring" style={{ width: size, height: size }}>
      <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`} role="img" aria-label={`${label || ''} ${pct(value)}`}>
        <circle cx={size / 2} cy={size / 2} r={radius} className="ring-track" strokeWidth={stroke} fill="none" />
        <circle
          cx={size / 2}
          cy={size / 2}
          r={radius}
          className="ring-value"
          strokeWidth={stroke}
          fill="none"
          strokeLinecap="round"
          strokeDasharray={circumference}
          strokeDashoffset={circumference * (1 - clamped / 100)}
          transform={`rotate(-90 ${size / 2} ${size / 2})`}
        />
      </svg>
      <div className="ring-center">
        <span className="ring-number" style={{ fontSize: size >= 110 ? '1.65rem' : size < 60 ? '0.7rem' : '1.05rem' }}>
          {pct(value)}
        </span>
        {sublabel && <span className="ring-sub">{sublabel}</span>}
      </div>
    </div>
  )
}

const W = 680
const H = 240
const PAD = { top: 16, right: 92, bottom: 30, left: 40 }

/**
 * Cumulative score (line) and individual quiz scores (dots) over submissions,
 * with the 50% and 80% classification thresholds as reference lines.
 * One y-axis (0-100%), crosshair + tooltip on hover, and a table view.
 */
export function ScoreTimeline({ points }) {
  const [hover, setHover] = useState(null)
  const [showTable, setShowTable] = useState(false)
  const svgRef = useRef(null)

  const geometry = useMemo(() => {
    const innerW = W - PAD.left - PAD.right
    const innerH = H - PAD.top - PAD.bottom
    const n = points.length
    const x = (i) => PAD.left + (n <= 1 ? innerW / 2 : (i / (n - 1)) * innerW)
    const y = (v) => PAD.top + innerH - (Math.max(0, Math.min(100, v)) / 100) * innerH
    const line = points.map((p, i) => `${i === 0 ? 'M' : 'L'}${x(i).toFixed(1)},${y(Number(p.cumulativePercent)).toFixed(1)}`).join(' ')
    return { x, y, line, innerW, innerH }
  }, [points])

  if (points.length === 0) return null
  const { x, y, line } = geometry

  const onMove = (event) => {
    const svg = svgRef.current
    if (!svg) return
    const rect = svg.getBoundingClientRect()
    const px = ((event.clientX - rect.left) / rect.width) * W
    let best = 0
    let bestDist = Infinity
    points.forEach((_, i) => {
      const d = Math.abs(x(i) - px)
      if (d < bestDist) {
        bestDist = d
        best = i
      }
    })
    setHover(best)
  }

  const hp = hover === null ? null : points[hover]
  const tooltipLeft = hover === null ? 0 : (x(hover) / W) * 100

  return (
    <div className="chart">
      <div className="chart-legend" aria-hidden>
        <span className="legend-item">
          <span className="legend-swatch legend-line" /> Cumulative score
        </span>
        <span className="legend-item">
          <span className="legend-swatch legend-dot" /> Individual quiz score
        </span>
        <button type="button" className="link-button chart-toggle" onClick={() => setShowTable((s) => !s)}>
          {showTable ? 'View chart' : 'View as table'}
        </button>
      </div>

      {showTable ? (
        <div className="table-wrap">
          <table className="table">
            <thead>
              <tr>
                <th>#</th>
                <th>Quiz</th>
                <th>Date</th>
                <th className="num">Quiz score</th>
                <th className="num">Cumulative</th>
              </tr>
            </thead>
            <tbody>
              {points.map((p, i) => (
                <tr key={p.attemptId}>
                  <td>{i + 1}</td>
                  <td>{p.quizTitle}</td>
                  <td>{shortDate(p.submittedAt)}</td>
                  <td className="num">{pct(p.scorePercent)}</td>
                  <td className="num">{pct(p.cumulativePercent)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <div className="chart-plot" onMouseLeave={() => setHover(null)}>
          <svg
            ref={svgRef}
            viewBox={`0 0 ${W} ${H}`}
            className="chart-svg"
            role="img"
            aria-label={`Cumulative score across ${points.length} quizzes, currently ${pct(points[points.length - 1].cumulativePercent)}`}
            onMouseMove={onMove}
          >
            {[0, 25, 50, 75, 100].map((v) => (
              <g key={v}>
                <line x1={PAD.left} x2={W - PAD.right} y1={y(v)} y2={y(v)} className="grid-line" />
                <text x={PAD.left - 8} y={y(v) + 4} className="axis-label" textAnchor="end">
                  {v}%
                </text>
              </g>
            ))}
            {[
              { v: 80, label: 'Top 80%' },
              { v: 50, label: 'Average 50%' },
            ].map((t) => (
              <g key={t.v}>
                <line x1={PAD.left} x2={W - PAD.right} y1={y(t.v)} y2={y(t.v)} className="threshold-line" />
                <text x={W - PAD.right + 8} y={y(t.v) + 4} className="threshold-label" textAnchor="start">
                  {t.label}
                </text>
              </g>
            ))}
            {hover !== null && <line x1={x(hover)} x2={x(hover)} y1={PAD.top} y2={H - PAD.bottom} className="crosshair" />}
            <path d={line} className="series-line" fill="none" />
            {points.map((p, i) => (
              <circle key={`q${p.attemptId}`} cx={x(i)} cy={y(Number(p.scorePercent))} r={4.5} className="series-dot-secondary" />
            ))}
            {points.map((p, i) => (
              <circle
                key={`c${p.attemptId}`}
                cx={x(i)}
                cy={y(Number(p.cumulativePercent))}
                r={hover === i ? 6 : i === points.length - 1 ? 5 : 0}
                className="series-dot"
              />
            ))}
            {points.length > 1 &&
              [0, points.length - 1].map((i) => (
                <text key={i} x={x(i)} y={H - 8} className="axis-label" textAnchor={i === 0 ? 'start' : 'end'}>
                  {shortDate(points[i].submittedAt)}
                </text>
              ))}
          </svg>
          {hp && (
            <div className="chart-tooltip" style={{ left: `${tooltipLeft}%` }} role="status">
              <div className="tooltip-title">{hp.quizTitle}</div>
              <div className="tooltip-meta">
                {KIND_LABEL[hp.kind]} · {shortDate(hp.submittedAt)}
              </div>
              <div className="tooltip-row">
                <span className="legend-swatch legend-dot" /> Quiz score <strong>{pct(hp.scorePercent)}</strong>
              </div>
              <div className="tooltip-row">
                <span className="legend-swatch legend-line" /> Cumulative <strong>{pct(hp.cumulativePercent)}</strong>
              </div>
            </div>
          )}
        </div>
      )}
    </div>
  )
}

/** Horizontal bars of topic accuracy. Single hue for magnitude; mastery carried by labelled badges. */
export function TopicBars({ topics, compact = false }) {
  const [hover, setHover] = useState(null)
  return (
    <ul className={`topic-bars ${compact ? 'topic-bars-compact' : ''}`}>
      {topics.map((t) => (
        <li
          key={t.topicId}
          className="topic-row"
          onMouseEnter={() => setHover(t.topicId)}
          onMouseLeave={() => setHover(null)}
        >
          <div className="topic-row-head">
            <span className="topic-name">{t.topicName}</span>
            <span className="topic-value">{pct(t.percent)}</span>
          </div>
          <div className="topic-track">
            <div
              className={`topic-fill ${t.mastery === 'WEAK' ? 'topic-fill-weak' : ''}`}
              style={{ width: `${Math.max(2, Number(t.percent))}%` }}
            />
            <span className="topic-marker" style={{ left: '60%' }} aria-hidden />
            <span className="topic-marker" style={{ left: '80%' }} aria-hidden />
            {hover === t.topicId && (
              <span className="mini-tooltip" role="status">
                {t.correct} of {t.total} correct · Module {t.modulePosition}
              </span>
            )}
          </div>
          {!compact && (
            <div className="topic-row-foot">
              <MasteryBadge mastery={t.mastery} />
              <span className="muted small">
                {t.correct}/{t.total} correct · Module {t.modulePosition}
              </span>
            </div>
          )}
          <span className="sr-only">
            {t.topicName}: {t.correct} of {t.total} correct, {MASTERY_META[t.mastery]?.label}
          </span>
        </li>
      ))}
    </ul>
  )
}
