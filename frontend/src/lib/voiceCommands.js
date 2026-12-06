// Spoken commands the NOVA assistants handle themselves instead of sending them to the AI.

const NUMBERS = { one: 1, two: 2, three: 3, four: 4, five: 5, first: 1, second: 2, third: 3, fourth: 4, fifth: 5 }
const OPEN = /^(?:please\s+)?(?:open|go to|show(?: me)?|take me to|navigate to)\s+(?:the\s+|my\s+)?(.+?)(?:\s+page)?[.!?]?$/i

function clean(text) {
  return (text || '').trim().toLowerCase().replace(/[.!?,]+$/g, '')
}

function letterIndex(text) {
  const t = clean(text)
  const m =
    t.match(/^(?:(?:it'?s|i think|i choose|i pick|my answer is|the answer is|answer|option|letter)\s+)*\(?([a-d])\)?$/) ||
    t.match(/^(?:option|answer|letter)\s+([a-d])\b/)
  if (m) return 'abcd'.indexOf(m[1])
  const words = { ay: 0, a: 0, eh: 0, bee: 1, be: 1, b: 1, see: 2, sea: 2, c: 2, dee: 3, d: 3 }
  const w = t.match(/^(?:option|answer|the answer is|letter)?\s*(ay|eh|bee|be|see|sea|dee)$/)
  return w ? words[w[1]] : -1
}

/**
 * @param portal 'student' or 'teacher'
 * @param ctx student: {courseId, practicePending}; teacher: {courses: [{id, title, subjectCode}]}
 * @returns null (send it to the AI) or one of:
 *   {type: 'stop'} {type: 'newChat'} {type: 'practice'} {type: 'answer', index}
 *   {type: 'navigate', href, say}
 */
export function parseCommand(text, portal, ctx = {}) {
  const t = clean(text)
  if (!t) return null
  if (/^(stop|stop listening|that'?s all|goodbye|bye|thank you,? (that'?s all|bye)|cancel)$/.test(t)) return { type: 'stop' }
  if (/^(new chat|start (a )?new chat|clear (the )?chat)$/.test(t)) return { type: 'newChat' }

  if (portal === 'student') {
    if (ctx.practicePending) {
      const index = letterIndex(t)
      if (index >= 0) return { type: 'answer', index }
    }
    if (/^(quiz me|test me|ask me a (practice )?question|practice question|give me a (practice )?question)( please)?$/.test(t)) {
      return { type: 'practice' }
    }
  }

  const m = t.match(OPEN)
  if (!m) return null
  const target = m[1].trim()

  if (portal === 'student') {
    if (/^(home|courses|course list|dashboard)$/.test(target)) return { type: 'navigate', href: '#/', say: 'Opening your courses.' }
    if (!ctx.courseId) return null
    const base = `#/courses/${ctx.courseId}`
    const mod = target.match(/^module\s+(\d|one|two|three|four|five)$/) || target.match(/^(first|second|third|fourth|fifth) module$/)
    if (mod) {
      const n = NUMBERS[mod[1]] || Number(mod[1])
      if (n >= 1 && n <= 5) return { type: 'navigate', href: `${base}/modules/${n}`, say: `Opening module ${n}.` }
    }
    if (/weak (topics|areas|spots)/.test(target)) return { type: 'navigate', href: `${base}/weak-topics`, say: 'Opening your weak topics.' }
    if (/(study )?plan/.test(target)) return { type: 'navigate', href: `${base}/plan`, say: 'Opening your study plan.' }
    if (/(analytics|marks|scores|results|progress)/.test(target)) return { type: 'navigate', href: `${base}/analytics`, say: 'Opening your marks.' }
    if (/(learning )?path/.test(target)) return { type: 'navigate', href: `${base}/path`, say: 'Opening your learning path.' }
    if (/^(this )?course( home)?$/.test(target)) return { type: 'navigate', href: base, say: 'Opening the course.' }
    return null
  }

  // teacher
  if (/^(home|courses|dashboard)$/.test(target)) return { type: 'navigate', href: '#/', say: 'Opening your courses.' }
  if (/^(marks|grades|gradebook|marks portal)$/.test(target)) return { type: 'navigate', href: '#/teacher/marks', say: 'Opening marks.' }
  if (/^(ai check|a i check|ai test|model check)$/.test(target)) return { type: 'navigate', href: '#/teacher/ai-check', say: 'Opening the AI check.' }
  const wantStudents = /\b(students|roster)\b/.test(target)
  const name = target.replace(/^(the\s+)?(students|roster)\s+(of|for|in)\s+/, '').replace(/\s+(students|roster|course|class)$/, '').trim()
  const course = (ctx.courses || []).find(
    (c) => clean(c.title) === name || clean(c.subjectCode) === name.replace(/\s+/g, '') || (name.length >= 3 && clean(c.title).includes(name)),
  )
  if (course) {
    return wantStudents
      ? { type: 'navigate', href: `#/teacher/courses/${course.id}/students`, say: `Opening the students of ${course.title}.` }
      : { type: 'navigate', href: `#/teacher/courses/${course.id}`, say: `Opening ${course.title}.` }
  }
  return null
}

/** How a practice question is read aloud. */
export function practiceSpeech(practice) {
  const letters = 'ABCD'
  const options = practice.options.map((o, i) => `${letters[i]}: ${o}.`).join(' ')
  return `Practice question. ${practice.prompt} ${options} Say A, B, C or D.`
}
