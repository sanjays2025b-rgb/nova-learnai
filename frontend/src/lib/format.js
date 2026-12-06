export const TIER_META = {
  TOP: { label: 'Top performer', short: 'Top', tone: 'good', description: 'Deeper notes and challenge quizzes' },
  AVERAGE: { label: 'Average', short: 'Average', tone: 'info', description: 'Guided notes and practice quizzes on your weak spots' },
  SLOW: { label: 'Needs support', short: 'Slow', tone: 'warning', description: 'Simpler step-by-step notes and extra practice' },
  UNCLASSIFIED: { label: 'Not classified yet', short: 'Baseline', tone: 'neutral', description: 'Finish the Module 1 quizzes to personalise your path' },
}

export const MASTERY_META = {
  STRONG: { label: 'Strong', tone: 'good' },
  DEVELOPING: { label: 'Developing', tone: 'info' },
  WEAK: { label: 'Weak', tone: 'critical' },
  INSUFFICIENT_DATA: { label: 'Not enough data', tone: 'neutral' },
}

export const KIND_LABEL = {
  BASELINE: 'Module 1 quiz',
  CHECKPOINT: 'Checkpoint',
  SPECIAL: 'Special quiz',
}

/** What a special quiz is for, by the learner's level when it was made. */
export const SPECIAL_LABEL = {
  TOP: 'Challenge quiz',
  AVERAGE: 'Practice quiz',
  SLOW: 'Step-by-step quiz',
  UNCLASSIFIED: 'Special quiz',
}

export const PERSONALIZATION_LABEL = {
  PENDING: 'Queued',
  GENERATING: 'Being written',
  READY: 'Ready',
  FAILED: 'Could not be generated',
}

export function fileSize(bytes) {
  if (bytes === null || bytes === undefined) return ''
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(0)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

export const STATUS_LABEL = {
  LOCKED: 'Locked',
  AVAILABLE: 'Ready to start',
  IN_PROGRESS: 'In progress',
  COMPLETED: 'Completed',
}

/** Formats a decimal percentage from the API ("66.67") without inventing precision. */
export function pct(value, digits = 1) {
  if (value === null || value === undefined) return '—'
  const n = Number(value)
  if (Number.isNaN(n)) return '—'
  return `${Number.isInteger(n) ? n : n.toFixed(digits).replace(/\.0$/, '')}%`
}

export function dateTime(iso) {
  if (!iso) return ''
  const d = new Date(iso)
  return d.toLocaleString(undefined, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })
}

export function shortDate(iso) {
  if (!iso) return ''
  return new Date(iso).toLocaleDateString(undefined, { day: 'numeric', month: 'short' })
}

export function initials(name = '') {
  return name
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((p) => p[0].toUpperCase())
    .join('')
}

export function plural(n, word, pluralWord = word + 's') {
  return `${n} ${n === 1 ? word : pluralWord}`
}
