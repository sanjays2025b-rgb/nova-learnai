// Renders the small Markdown subset used by lessons and the assistant:
// headings (#, ##, ###), paragraphs, "- " and "1. " lists, fenced code, **bold**, *italic* and `inline code`.
// Builds React elements directly (no HTML injection), so AI output can't inject markup.

function renderInline(text, keyPrefix) {
  const parts = []
  const pattern = /(\*\*[^*]+\*\*|`[^`]+`|\*[^*\s][^*]*\*)/g
  let last = 0
  let match
  let i = 0
  while ((match = pattern.exec(text)) !== null) {
    if (match.index > last) parts.push(text.slice(last, match.index))
    const token = match[0]
    if (token.startsWith('**')) parts.push(<strong key={`${keyPrefix}-b${i++}`}>{token.slice(2, -2)}</strong>)
    else if (token.startsWith('*')) parts.push(<em key={`${keyPrefix}-i${i++}`}>{token.slice(1, -1)}</em>)
    else parts.push(<code key={`${keyPrefix}-c${i++}`} className="inline-code">{token.slice(1, -1)}</code>)
    last = match.index + token.length
  }
  if (last < text.length) parts.push(text.slice(last))
  return parts
}

function parseBlocks(source) {
  const lines = (source || '').replace(/\r\n/g, '\n').split('\n')
  const blocks = []
  let i = 0
  while (i < lines.length) {
    const line = lines[i]
    if (line.trim().startsWith('```')) {
      const code = []
      i++
      while (i < lines.length && !lines[i].trim().startsWith('```')) code.push(lines[i++])
      i++ // closing fence (or end of input)
      blocks.push({ type: 'code', text: code.join('\n') })
      continue
    }
    const heading = line.match(/^(#{1,4})\s+(.*)$/)
    if (heading) {
      blocks.push({ type: 'heading', level: heading[1].length, text: heading[2] })
      i++
      continue
    }
    if (/^\s*[-*]\s+/.test(line)) {
      const items = []
      while (i < lines.length && /^\s*[-*]\s+/.test(lines[i])) items.push(lines[i++].replace(/^\s*[-*]\s+/, ''))
      blocks.push({ type: 'ul', items })
      continue
    }
    if (/^\s*\d+[.)]\s+/.test(line)) {
      const items = []
      while (i < lines.length && /^\s*\d+[.)]\s+/.test(lines[i])) items.push(lines[i++].replace(/^\s*\d+[.)]\s+/, ''))
      blocks.push({ type: 'ol', items })
      continue
    }
    if (line.trim() === '') {
      i++
      continue
    }
    const para = []
    while (
      i < lines.length &&
      lines[i].trim() !== '' &&
      !lines[i].trim().startsWith('```') &&
      !/^(#{1,4})\s+/.test(lines[i]) &&
      !/^\s*[-*]\s+/.test(lines[i]) &&
      !/^\s*\d+[.)]\s+/.test(lines[i])
    ) {
      para.push(lines[i++])
    }
    blocks.push({ type: 'p', text: para.join(' ') })
  }
  return blocks
}

export default function Markdown({ text, className = '' }) {
  const blocks = parseBlocks(text)
  return (
    <div className={`prose ${className}`}>
      {blocks.map((block, idx) => {
        const key = `b${idx}`
        switch (block.type) {
          case 'code':
            return (
              <pre key={key} className="code-block">
                <code>{block.text}</code>
              </pre>
            )
          case 'heading': {
            const Tag = `h${Math.min(6, block.level + 2)}`
            return <Tag key={key}>{renderInline(block.text, key)}</Tag>
          }
          case 'ul':
            return (
              <ul key={key}>
                {block.items.map((item, j) => (
                  <li key={j}>{renderInline(item, `${key}-${j}`)}</li>
                ))}
              </ul>
            )
          case 'ol':
            return (
              <ol key={key}>
                {block.items.map((item, j) => (
                  <li key={j}>{renderInline(item, `${key}-${j}`)}</li>
                ))}
              </ol>
            )
          default:
            return <p key={key}>{renderInline(block.text, key)}</p>
        }
      })}
    </div>
  )
}
