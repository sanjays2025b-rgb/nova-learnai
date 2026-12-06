import { useId, useLayoutEffect, useRef } from 'react'

const INDENT = '    '

/**
 * A small Python-friendly code box: Tab indents, Shift+Tab un-indents, Enter keeps the indentation (one level more
 * after a line ending in ":"). Press Escape, then Tab, to move focus out of the editor.
 */
export default function CodeEditor({ value, onChange, readOnly = false, rows = 10, label = 'Python code', className = '' }) {
  const ref = useRef(null)
  const escaped = useRef(false)
  const hintId = useId()

  // Where the caret goes after our own edit. It is placed as soon as React has written the new text, before the
  // browser handles the next key, so fast typing can't land in the wrong place.
  const pendingCaret = useRef(null)
  useLayoutEffect(() => {
    if (pendingCaret.current !== null && ref.current) {
      ref.current.setSelectionRange(pendingCaret.current, pendingCaret.current)
      pendingCaret.current = null
    }
  }, [value])

  const replace = (start, end, text, caret) => {
    pendingCaret.current = caret
    onChange(value.slice(0, start) + text + value.slice(end))
  }

  const onKeyDown = (e) => {
    if (readOnly) return
    const el = e.currentTarget
    const { selectionStart: start, selectionEnd: end } = el
    if (e.key === 'Escape') {
      escaped.current = true
      return
    }
    if (e.key === 'Tab') {
      if (escaped.current) {
        escaped.current = false
        return
      }
      e.preventDefault()
      const lineStart = value.lastIndexOf('\n', start - 1) + 1
      if (e.shiftKey) {
        const removable = value.slice(lineStart, lineStart + INDENT.length).match(/^ {1,4}/)?.[0].length || 0
        if (removable) replace(lineStart, lineStart + removable, '', Math.max(lineStart, start - removable))
        return
      }
      replace(start, end, INDENT, start + INDENT.length)
      return
    }
    escaped.current = false
    if (e.key === 'Enter' && !e.ctrlKey && !e.metaKey) {
      e.preventDefault()
      const lineStart = value.lastIndexOf('\n', start - 1) + 1
      const line = value.slice(lineStart, start)
      let indent = line.match(/^\s*/)[0]
      if (line.trimEnd().endsWith(':')) indent += INDENT
      replace(start, end, `\n${indent}`, start + 1 + indent.length)
    }
  }

  return (
    <div className={`code-editor ${className}`}>
      <textarea
        ref={ref}
        className="code-input"
        value={value}
        onChange={(e) => onChange(e.target.value)}
        onKeyDown={onKeyDown}
        readOnly={readOnly}
        rows={rows}
        spellCheck={false}
        autoCapitalize="off"
        autoComplete="off"
        autoCorrect="off"
        aria-label={label}
        aria-describedby={readOnly ? undefined : hintId}
      />
      {!readOnly && (
        <span id={hintId} className="sr-only">
          Tab indents. Press Escape then Tab to leave the editor.
        </span>
      )}
    </div>
  )
}
