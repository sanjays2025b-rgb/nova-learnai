// Small CSV writer for downloads that open cleanly in Excel and Google Sheets.

/** One cell. Text that a spreadsheet would run as a formula (=, +, -, @) is prefixed with ' to keep it as text. */
export function csvCell(value) {
  if (value === null || value === undefined) return ''
  if (typeof value === 'number') return Number.isFinite(value) ? String(value) : ''
  let text = String(value)
  if (/^[=+\-@\t\r]/.test(text)) text = `'${text}`
  if (/[",\n\r]/.test(text)) text = `"${text.replace(/"/g, '""')}"`
  return text
}

export function toCsv(rows) {
  return rows.map((row) => row.map(csvCell).join(',')).join('\r\n')
}

/** Starts a download of rows as a UTF-8 CSV file (with a byte-order mark so Excel reads accents correctly). */
export function downloadCsv(filename, rows) {
  const blob = new Blob(['﻿' + toCsv(rows)], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  document.body.appendChild(a)
  a.click()
  a.remove()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

/** A file-name-safe version of a label, e.g. "BIO 101/A" -> "BIO-101-A". */
export function safeFileName(label) {
  return String(label || 'export').replace(/[^A-Za-z0-9._-]+/g, '-').replace(/^-+|-+$/g, '') || 'export'
}
