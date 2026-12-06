import { useState } from 'react'
import Icon from './Icon'
import { MASTERY_META, TIER_META } from '../lib/format'

export function Button({ variant = 'primary', size = 'md', icon, iconRight, loading, children, className = '', ...props }) {
  return (
    <button className={`btn btn-${variant} btn-${size} ${className}`} disabled={loading || props.disabled} {...props}>
      {loading ? <span className="spinner spinner-sm" aria-hidden /> : icon && <Icon name={icon} size={16} />}
      {children && <span>{children}</span>}
      {iconRight && !loading && <Icon name={iconRight} size={16} />}
    </button>
  )
}

export function LinkButton({ href, variant = 'primary', size = 'md', icon, iconRight, children, className = '' }) {
  return (
    <a href={href} className={`btn btn-${variant} btn-${size} ${className}`}>
      {icon && <Icon name={icon} size={16} />}
      <span>{children}</span>
      {iconRight && <Icon name={iconRight} size={16} />}
    </a>
  )
}

export function Card({ title, subtitle, action, children, className = '', padded = true }) {
  return (
    <section className={`card ${padded ? 'card-padded' : ''} ${className}`}>
      {(title || action) && (
        <header className="card-header">
          <div>
            {title && <h2 className="card-title">{title}</h2>}
            {subtitle && <p className="card-subtitle">{subtitle}</p>}
          </div>
          {action}
        </header>
      )}
      {children}
    </section>
  )
}

export function Badge({ tone = 'neutral', icon, children }) {
  return (
    <span className={`badge badge-${tone}`}>
      {icon && <Icon name={icon} size={12} strokeWidth={2.2} />}
      {children}
    </span>
  )
}

const TONE_ICON = { good: 'trendUp', info: 'compass', warning: 'bulb', neutral: 'clock', critical: 'alert' }

export function TierBadge({ tier, size }) {
  const meta = TIER_META[tier] || TIER_META.UNCLASSIFIED
  return (
    <span className={`badge badge-${meta.tone} ${size === 'lg' ? 'badge-lg' : ''}`}>
      <Icon name={TONE_ICON[meta.tone]} size={size === 'lg' ? 14 : 12} strokeWidth={2.2} />
      {meta.label}
    </span>
  )
}

export function MasteryBadge({ mastery }) {
  const meta = MASTERY_META[mastery] || MASTERY_META.INSUFFICIENT_DATA
  const icon = { good: 'checkCircle', info: 'compass', critical: 'alert', neutral: 'clock' }[meta.tone]
  return <Badge tone={meta.tone} icon={icon}>{meta.label}</Badge>
}

export function ProgressBar({ value, max = 100, label, tone = 'accent' }) {
  const pct = max > 0 ? Math.max(0, Math.min(100, (value / max) * 100)) : 0
  return (
    <div className="progress" role="progressbar" aria-valuenow={Math.round(pct)} aria-valuemin={0} aria-valuemax={100} aria-label={label}>
      <div className={`progress-fill progress-${tone}`} style={{ width: `${pct}%` }} />
    </div>
  )
}

export function Spinner({ label = 'Loading' }) {
  return (
    <div className="center-state" role="status">
      <span className="spinner" aria-hidden />
      <span className="sr-only">{label}</span>
    </div>
  )
}

export function Skeleton({ height = 16, width = '100%', radius = 8, className = '' }) {
  return <span className={`skeleton ${className}`} style={{ height, width, borderRadius: radius }} aria-hidden />
}

export function PageSkeleton() {
  return (
    <div className="page" aria-busy="true" aria-label="Loading">
      <Skeleton height={14} width={120} />
      <Skeleton height={34} width="45%" className="mt-2" />
      <div className="grid grid-4 mt-6">
        {[0, 1, 2, 3].map((i) => (
          <div className="card card-padded" key={i}>
            <Skeleton height={12} width="50%" />
            <Skeleton height={28} width="70%" className="mt-3" />
          </div>
        ))}
      </div>
      <div className="grid grid-2 mt-6">
        {[0, 1].map((i) => (
          <div className="card card-padded" key={i}>
            <Skeleton height={14} width="40%" />
            {[0, 1, 2, 3].map((j) => (
              <Skeleton key={j} height={44} className="mt-3" />
            ))}
          </div>
        ))}
      </div>
    </div>
  )
}

export function EmptyState({ icon = 'sparkles', title, children, action }) {
  return (
    <div className="empty-state">
      <div className="empty-icon">
        <Icon name={icon} size={22} />
      </div>
      <h3>{title}</h3>
      {children && <p>{children}</p>}
      {action && <div className="mt-4">{action}</div>}
    </div>
  )
}

export function ErrorState({ error, onRetry, title = "We couldn't load this" }) {
  const locked = error?.code === 'MODULE_LOCKED' || error?.code === 'QUIZ_NOT_AVAILABLE'
  return (
    <div className={`error-state ${locked ? 'error-state-locked' : ''}`} role="alert">
      <div className="empty-icon">
        <Icon name={locked ? 'lock' : 'alert'} size={22} />
      </div>
      <h3>{locked ? 'Not unlocked yet' : title}</h3>
      <p>{error?.message || 'Unknown error.'}</p>
      {onRetry && !locked && (
        <Button variant="secondary" icon="refresh" onClick={onRetry} className="mt-4">
          Try again
        </Button>
      )}
    </div>
  )
}

export function PageHeader({ eyebrow, title, description, actions, back }) {
  return (
    <header className="page-header">
      <div>
        {back && (
          <a className="back-link" href={back.href}>
            <Icon name="arrowLeft" size={14} /> {back.label}
          </a>
        )}
        {eyebrow && <p className="eyebrow">{eyebrow}</p>}
        <h1>{title}</h1>
        {description && <p className="page-description">{description}</p>}
      </div>
      {actions && <div className="page-actions">{actions}</div>}
    </header>
  )
}

export function StatTile({ label, value, hint, icon, children }) {
  return (
    <div className="card card-padded stat-tile">
      <div className="stat-label">
        {icon && <Icon name={icon} size={15} />}
        {label}
      </div>
      <div className="stat-value">{value}</div>
      {hint && <div className="stat-hint">{hint}</div>}
      {children}
    </div>
  )
}

export function Alert({ tone = 'info', icon = 'bulb', title, children }) {
  return (
    <div className={`alert alert-${tone}`} role={tone === 'critical' ? 'alert' : 'status'}>
      <Icon name={icon} size={18} />
      <div>
        {title && <strong>{title}</strong>}
        {children && <div>{children}</div>}
      </div>
    </div>
  )
}

/** Shows a code (teacher or subject code) with a copy button. */
export function CopyCode({ value, dark = false }) {
  const [copied, setCopied] = useState(false)
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(value)
      setCopied(true)
      setTimeout(() => setCopied(false), 1500)
    } catch {
      // clipboard blocked: the code stays visible and selectable
    }
  }
  return (
    <span className={`copy-code ${dark ? 'copy-code-dark' : ''}`}>
      <code>{value}</code>
      <button type="button" onClick={copy} className="copy-code-btn" aria-label={`Copy ${value}`} title="Copy">
        <Icon name={copied ? 'check' : 'copy'} size={14} />
      </button>
      <span className="sr-only" aria-live="polite">
        {copied ? 'Copied' : ''}
      </span>
    </span>
  )
}

export function TextField({ label, error, hint, as = 'input', className = '', ...props }) {
  const Tag = as
  return (
    <label className={`field ${className}`}>
      <span className="field-label">{label}</span>
      <Tag className={`input ${as === 'textarea' ? 'textarea' : ''} ${error ? 'input-error' : ''}`} aria-invalid={!!error} {...props} />
      {error && <span className="field-error">{error}</span>}
      {hint && !error && <span className="field-hint">{hint}</span>}
    </label>
  )
}

/** A confirm step inline, instead of a blocking browser dialog. */
export function ConfirmButton({ children, confirmLabel = 'Confirm', onConfirm, variant = 'ghost', icon, size = 'sm', loading }) {
  const [asking, setAsking] = useState(false)
  if (!asking) {
    return (
      <Button variant={variant} size={size} icon={icon} onClick={() => setAsking(true)} loading={loading}>
        {children}
      </Button>
    )
  }
  return (
    <span className="confirm-inline">
      <Button variant="danger" size={size} onClick={() => { setAsking(false); onConfirm() }}>
        {confirmLabel}
      </Button>
      <Button variant="ghost" size={size} onClick={() => setAsking(false)}>
        Cancel
      </Button>
    </span>
  )
}
