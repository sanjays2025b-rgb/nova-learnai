import { useMemo, useState } from 'react'
import { api } from '../../lib/api'
import { navigate } from '../../lib/router'
import { useAsync } from '../../lib/useAsync'
import { dateTime, pct, plural, TIER_META } from '../../lib/format'
import { downloadCsv, safeFileName } from '../../lib/csv'
import Icon from '../../components/Icon'
import { Button, Card, EmptyState, ErrorState, LinkButton, PageHeader, PageSkeleton, StatTile, TierBadge } from '../../components/ui'

const TIERS = ['TOP', 'AVERAGE', 'SLOW', 'UNCLASSIFIED']
const TIER_RANK = { TOP: 0, AVERAGE: 1, SLOW: 2, UNCLASSIFIED: 3 }

/** Score band used for cell shading; the number is always shown too, so colour is never the only signal. */
function band(percent) {
  if (percent === null || percent === undefined) return 'none'
  const p = Number(percent)
  if (p >= 80) return 'high'
  if (p >= 50) return 'mid'
  return 'low'
}

function Grade({ cell, label }) {
  if (!cell) {
    return (
      <span className="grade grade-none" title={`${label}: not submitted`}>
        —
      </span>
    )
  }
  return (
    <span className={`grade grade-${band(cell.percent)}`} title={`${label}: ${cell.correct}/${cell.total} correct${cell.submittedAt ? ` · ${dateTime(cell.submittedAt)}` : ''}`}>
      {pct(cell.percent, 0)}
    </span>
  )
}

function num(v) {
  return v === null || v === undefined ? null : Number(v)
}

/** Sort comparator for a column key; empty values always go last. */
function comparator(key, dir) {
  const value = (s) => {
    if (key === 'name') return s.fullName.toLowerCase()
    if (key === 'cum') return num(s.cumulativePercent)
    if (key === 'rank') return s.rank
    if (key === 'tier') return TIER_RANK[s.tier]
    if (key === 'special') return num(s.specialPercent)
    if (key === 'activity') return s.lastActivityAt
    if (key.startsWith('q:')) return num(s.grades[key.slice(2)]?.percent)
    if (key.startsWith('m:')) return num(s.modules[Number(key.slice(2)) - 1]?.percent)
    return null
  }
  return (a, b) => {
    const va = value(a)
    const vb = value(b)
    if (va === null || va === undefined) return vb === null || vb === undefined ? a.fullName.localeCompare(b.fullName) : 1
    if (vb === null || vb === undefined) return -1
    const c = typeof va === 'string' ? va.localeCompare(vb) : va - vb
    return (dir === 'asc' ? c : -c) || a.fullName.localeCompare(b.fullName)
  }
}

// Columns whose natural first click is "smallest first".
const ASC_FIRST = new Set(['name', 'rank', 'tier'])

function SortTh({ id, sort, onSort, children, className = '', title, colSpan }) {
  const active = sort.key === id
  return (
    <th className={className} aria-sort={active ? (sort.dir === 'asc' ? 'ascending' : 'descending') : 'none'} title={title} colSpan={colSpan}>
      <button type="button" className={`th-sort ${active ? 'th-sort-active' : ''}`} onClick={() => onSort(id)}>
        {children}
        {active && <Icon name="arrowRight" size={11} className={sort.dir === 'asc' ? 'rot-270' : 'rot-90'} />}
      </button>
    </th>
  )
}

function CourseSwitcher({ courses, selected }) {
  return (
    <div className="marks-courses" role="tablist" aria-label="Courses">
      {courses.map((c) => {
        const counts = c.tierCounts || {}
        const total = c.studentCount || 0
        return (
          <button
            key={c.courseId}
            type="button"
            role="tab"
            aria-selected={selected === c.courseId}
            className={`marks-course ${selected === c.courseId ? 'marks-course-active' : ''}`}
            onClick={() => navigate(`/teacher/marks?course=${c.courseId}`)}
          >
            <span className="marks-course-code">
              {c.subjectCode}
              {!c.published && <span className="muted"> · draft</span>}
            </span>
            <strong className="marks-course-title">{c.title}</strong>
            <span className="marks-course-meta">
              {plural(total, 'student')} · {c.averagePercent === null ? 'no marks yet' : `${pct(c.averagePercent)} average`}
            </span>
            <span className="tier-strip" aria-label={TIERS.map((t) => `${counts[t] || 0} ${TIER_META[t].short}`).join(', ')}>
              {total > 0 &&
                TIERS.filter((t) => counts[t]).map((t) => (
                  <span key={t} className={`tier-strip-${t.toLowerCase()}`} style={{ flexGrow: counts[t] }} />
                ))}
            </span>
          </button>
        )
      })}
    </div>
  )
}

function Distribution({ histogram, studentCount }) {
  const [hover, setHover] = useState(null)
  const max = Math.max(1, ...histogram)
  const scored = histogram.reduce((a, b) => a + b, 0)
  return (
    <div>
      <div className="histo" role="img" aria-label={histogram.map((n, i) => `${n} students scored ${i * 10} to ${i === 9 ? 100 : i * 10 + 9} percent`).join('; ')}>
        {histogram.map((n, i) => (
          <div key={i} className="histo-col" onMouseEnter={() => setHover(i)} onMouseLeave={() => setHover(null)}>
            <span className="histo-count">{n > 0 ? n : ''}</span>
            <div className={`histo-bar ${n === 0 ? 'histo-bar-empty' : ''}`} style={{ height: `${(n / max) * 100}%` }} />
            {hover === i && (
              <span className="mini-tooltip" role="status">
                {plural(n, 'student')} · {i * 10}–{i === 9 ? 100 : i * 10 + 9}%
              </span>
            )}
          </div>
        ))}
      </div>
      <div className="histo-axis" aria-hidden>
        {histogram.map((_, i) => (
          <span key={i}>{i * 10}</span>
        ))}
      </div>
      <div className="histo-zones" aria-hidden>
        <span style={{ flexGrow: 5 }}>Needs support · below 50%</span>
        <span style={{ flexGrow: 3 }}>Average · 50–79%</span>
        <span style={{ flexGrow: 2 }}>Top · 80%+</span>
      </div>
      <p className="muted small mt-2">
        {scored} of {plural(studentCount, 'student')} have marks. Students with no answers yet are not shown.
      </p>
    </div>
  )
}

function ClassTopics({ topics }) {
  if (!topics.length) return <p className="muted">Topics appear once students submit quizzes.</p>
  const sorted = [...topics].sort((a, b) => Number(a.percent) - Number(b.percent))
  return (
    <ul className="class-topics">
      {sorted.map((t) => (
        <li key={t.topicId}>
          <div className="class-topic-head">
            <span>
              <strong>{t.topic}</strong> <span className="muted small">Module {t.modulePosition}</span>
            </span>
            <span className="num">{pct(t.percent)}</span>
          </div>
          <div className="topic-track">
            <div className={`topic-fill ${band(t.percent) === 'low' ? 'topic-fill-weak' : ''}`} style={{ width: `${Math.max(2, Number(t.percent))}%` }} />
          </div>
          <span className="muted small">
            {t.correct}/{t.total} answers correct
            {t.studentsWeak > 0 && ` · weak for ${plural(t.studentsWeak, 'student')}`}
          </span>
        </li>
      ))}
    </ul>
  )
}

function QuizAnalysis({ quizzes }) {
  if (!quizzes.length) return <EmptyState icon="list" title="No published quizzes yet">Publish a quiz to see how the class does on it.</EmptyState>
  return (
    <div className="quiz-analysis">
      {quizzes.map((q) => (
        <article key={q.quizId} className="quiz-analysis-item">
          <header>
            <span className="muted small">Module {q.modulePosition}</span>
            <h3>{q.title}</h3>
          </header>
          <dl className="quiz-analysis-stats">
            <div>
              <dt>Submitted</dt>
              <dd>
                {q.submissions}
                <span className="muted"> / {q.submissions + q.notSubmitted}</span>
              </dd>
            </div>
            <div>
              <dt>Average</dt>
              <dd>{q.averagePercent === null ? '—' : pct(q.averagePercent)}</dd>
            </div>
            <div>
              <dt>Range</dt>
              <dd>{q.lowestPercent === null ? '—' : `${pct(q.lowestPercent, 0)}–${pct(q.highestPercent, 0)}`}</dd>
            </div>
          </dl>
          {q.submissions > 0 && (
            <div className="range-track" aria-hidden>
              <span className="range-fill" style={{ left: `${Number(q.lowestPercent)}%`, width: `${Math.max(1, Number(q.highestPercent) - Number(q.lowestPercent))}%` }} />
              <span className="range-avg" style={{ left: `${Number(q.averagePercent)}%` }} />
            </div>
          )}
          {q.hardestQuestions.length > 0 && (
            <div className="hardest">
              <span className="muted small">Most missed</span>
              <ol>
                {q.hardestQuestions.map((h) => (
                  <li key={h.questionId}>
                    <span className="hardest-prompt">{h.prompt}</span>
                    <span className={`grade grade-${band(h.correctPercent)}`} title={`${h.correct} of ${h.answered} answered correctly`}>
                      {pct(h.correctPercent, 0)}
                    </span>
                  </li>
                ))}
              </ol>
            </div>
          )}
        </article>
      ))}
    </div>
  )
}

function gradebookCsv(book) {
  const head = ['Rank', 'Student', 'Username', 'Level', 'Cumulative %', 'Correct', 'Answered']
  for (const c of book.columns) head.push(`M${c.modulePosition} ${c.title} %`)
  for (let p = 1; p <= 5; p++) head.push(`Module ${p} %`)
  head.push('AI practice %', 'AI quizzes done', 'Quizzes submitted', 'Modules completed', 'Weak topics', 'Last activity')
  const rows = [head]
  const n = (v) => (v === null || v === undefined ? null : Number(v))
  for (const s of book.students) {
    const row = [s.rank, s.fullName, s.username, TIER_META[s.tier]?.short || s.tier, n(s.cumulativePercent), s.correctAnswers, s.answeredQuestions]
    for (const c of book.columns) row.push(n(s.grades[String(c.quizId)]?.percent))
    for (const m of s.modules) row.push(n(m.percent))
    row.push(n(s.specialPercent), `${s.specialSubmitted}/${s.specialAssigned}`, s.quizzesSubmitted, s.modulesCompleted, s.weakTopics.join('; '), s.lastActivityAt ? new Date(s.lastActivityAt).toLocaleString() : '')
    rows.push(row)
  }
  return rows
}

function Gradebook({ book }) {
  const [view, setView] = useState('quizzes')
  const [tier, setTier] = useState('ALL')
  const [search, setSearch] = useState('')
  const [sort, setSort] = useState({ key: 'name', dir: 'asc' })
  const counts = book.stats.tierCounts || {}

  const onSort = (key) => setSort((s) => (s.key === key ? { key, dir: s.dir === 'asc' ? 'desc' : 'asc' } : { key, dir: ASC_FIRST.has(key) ? 'asc' : 'desc' }))

  const rows = useMemo(() => {
    const q = search.trim().toLowerCase()
    const list = book.students.filter(
      (s) => (tier === 'ALL' || s.tier === tier) && (!q || s.fullName.toLowerCase().includes(q) || s.username.toLowerCase().includes(q)),
    )
    return list.sort(comparator(sort.key, sort.dir))
  }, [book, tier, search, sort])

  // Columns grouped by module for the two-row header.
  const groups = useMemo(() => {
    const g = []
    for (const c of book.columns) {
      const last = g.at(-1)
      if (last && last.position === c.modulePosition) last.columns.push(c)
      else g.push({ position: c.modulePosition, title: c.moduleTitle, columns: [c] })
    }
    return g
  }, [book])

  const moduleAverages = useMemo(() => {
    const out = []
    for (let p = 1; p <= 5; p++) {
      let c = 0
      let t = 0
      for (const s of book.students) {
        c += s.modules[p - 1].correct
        t += s.modules[p - 1].total
      }
      out.push(t ? (c * 100) / t : null)
    }
    return out
  }, [book])
  const quizAvg = Object.fromEntries(book.quizzes.map((q) => [q.quizId, q.averagePercent]))

  const exportCsv = () => {
    const date = new Date().toISOString().slice(0, 10)
    downloadCsv(`${safeFileName(book.subjectCode)}-marks-${date}.csv`, gradebookCsv(book))
  }

  const quizView = view === 'quizzes' && book.columns.length > 0

  return (
    <Card
      title="Gradebook"
      subtitle="Every student’s mark on every quiz. Hover a mark for the exact score and date."
      padded={false}
      className="mt-6"
      action={
        <Button variant="secondary" size="sm" icon="download" onClick={exportCsv} disabled={!book.students.length}>
          Download CSV
        </Button>
      }
    >
      <div className="table-toolbar gradebook-toolbar">
        <div className="segmented" role="tablist" aria-label="Filter by level">
          {['ALL', ...TIERS].map((t) => (
            <button key={t} type="button" role="tab" aria-selected={tier === t} className={tier === t ? 'active' : ''} onClick={() => setTier(t)}>
              {t === 'ALL' ? `All (${book.stats.studentCount})` : `${t === 'UNCLASSIFIED' ? 'Not placed' : TIER_META[t].short} (${counts[t] || 0})`}
            </button>
          ))}
        </div>
        <div className="gradebook-tools">
          <label className="search-box">
            <Icon name="search" size={15} />
            <input className="input" type="search" placeholder="Find a student" value={search} onChange={(e) => setSearch(e.target.value)} aria-label="Find a student" />
          </label>
          <div className="segmented" role="tablist" aria-label="Columns">
            <button type="button" role="tab" aria-selected={view === 'quizzes'} className={view === 'quizzes' ? 'active' : ''} onClick={() => setView('quizzes')}>
              By quiz
            </button>
            <button type="button" role="tab" aria-selected={view === 'modules'} className={view === 'modules' ? 'active' : ''} onClick={() => setView('modules')}>
              By module
            </button>
          </div>
        </div>
      </div>

      {book.students.length === 0 ? (
        <EmptyState icon="users" title="No students yet">
          Share your teacher code and the subject code {book.subjectCode}. Students appear here once they join.
        </EmptyState>
      ) : (
        <div className="table-wrap gradebook-wrap">
          <table className="table gradebook">
            <thead>
              <tr className="gradebook-groups">
                <th className="sticky-col" rowSpan={2}>
                  <button type="button" className={`th-sort ${sort.key === 'name' ? 'th-sort-active' : ''}`} onClick={() => onSort('name')}>
                    Student
                    {sort.key === 'name' && <Icon name="arrowRight" size={11} className={sort.dir === 'asc' ? 'rot-270' : 'rot-90'} />}
                  </button>
                </th>
                {quizView
                  ? groups.map((g) => (
                      <th key={g.position} colSpan={g.columns.length} className="group-head">
                        Module {g.position}
                        <span className="muted"> · {g.title}</span>
                      </th>
                    ))
                  : (
                    <th colSpan={5} className="group-head">
                      Module marks <span className="muted">· all quizzes in the module, AI practice included</span>
                    </th>
                  )}
                <th colSpan={4} className="group-head group-head-total">
                  Overall
                </th>
              </tr>
              <tr>
                {quizView
                  ? book.columns.map((c) => (
                      <SortTh key={c.quizId} id={`q:${c.quizId}`} sort={sort} onSort={onSort} className="num quiz-col" title={`${c.title} · ${plural(c.questionCount, 'question')}${c.published ? '' : ' · unpublished'}`}>
                        <span className="quiz-col-title">{c.title}</span>
                      </SortTh>
                    ))
                  : [1, 2, 3, 4, 5].map((p) => (
                      <SortTh key={p} id={`m:${p}`} sort={sort} onSort={onSort} className="num">
                        M{p}
                      </SortTh>
                    ))}
                <SortTh id="special" sort={sort} onSort={onSort} className="num" title="Average on the AI special quizzes made for each student (done / given)">
                  AI practice
                </SortTh>
                <SortTh id="cum" sort={sort} onSort={onSort} className="num">
                  Cumulative
                </SortTh>
                <SortTh id="tier" sort={sort} onSort={onSort}>
                  Level
                </SortTh>
                <SortTh id="rank" sort={sort} onSort={onSort} className="num">
                  Rank
                </SortTh>
              </tr>
            </thead>
            <tbody>
              {rows.map((s) => (
                <tr key={s.studentId}>
                  <th scope="row" className="sticky-col">
                    <a href={`#/teacher/courses/${book.courseId}/students/${s.studentId}`}>{s.fullName}</a>
                    <span className="muted small block">@{s.username}</span>
                  </th>
                  {quizView
                    ? book.columns.map((c) => (
                        <td key={c.quizId} className="num">
                          <Grade cell={s.grades[String(c.quizId)]} label={c.title} />
                        </td>
                      ))
                    : s.modules.map((m) => (
                        <td key={m.position} className="num">
                          <Grade cell={m.total ? m : null} label={`Module ${m.position}`} />
                        </td>
                      ))}
                  <td className="num">
                    {s.specialAssigned === 0 ? (
                      <span className="muted small">none</span>
                    ) : (
                      <>
                        {s.specialPercent === null ? (
                          <span className="grade grade-none" title="AI practice: none submitted yet">
                            —
                          </span>
                        ) : (
                          <span className={`grade grade-${band(s.specialPercent)}`} title="Average on the AI special quizzes this student submitted">
                            {pct(s.specialPercent, 0)}
                          </span>
                        )}
                        <span className="muted small block">
                          {s.specialSubmitted}/{s.specialAssigned} done
                        </span>
                      </>
                    )}
                  </td>
                  <td className="num">
                    {s.cumulativePercent === null ? (
                      <span className="muted">—</span>
                    ) : (
                      <>
                        <strong>{pct(s.cumulativePercent)}</strong>
                        <span className="muted small block">
                          {s.correctAnswers}/{s.answeredQuestions}
                        </span>
                      </>
                    )}
                  </td>
                  <td>
                    <TierBadge tier={s.tier} />
                  </td>
                  <td className="num">{s.rank ?? <span className="muted">—</span>}</td>
                </tr>
              ))}
            </tbody>
            <tfoot>
              <tr>
                <th scope="row" className="sticky-col">
                  Class average
                </th>
                {quizView
                  ? book.columns.map((c) => (
                      <td key={c.quizId} className="num">
                        {quizAvg[c.quizId] === null || quizAvg[c.quizId] === undefined ? <span className="muted">—</span> : pct(quizAvg[c.quizId], 0)}
                      </td>
                    ))
                  : moduleAverages.map((a, i) => (
                      <td key={i} className="num">
                        {a === null ? <span className="muted">—</span> : pct(a, 0)}
                      </td>
                    ))}
                <td />
                <td className="num">{book.stats.averagePercent === null ? '—' : pct(book.stats.averagePercent)}</td>
                <td colSpan={2} />
              </tr>
            </tfoot>
          </table>
          {rows.length === 0 && <p className="muted center-text">No students match.</p>}
        </div>
      )}
      <p className="muted small table-foot">
        {plural(rows.length, 'student')} shown. Cumulative counts every answer in the course, AI practice included. Marks: <span className="grade grade-high">80%+</span>{' '}
        <span className="grade grade-mid">50–79%</span> <span className="grade grade-low">below 50%</span> <span className="grade grade-none">—</span> not submitted.
      </p>
    </Card>
  )
}

function CourseMarks({ courseId }) {
  const { data: book, error, loading, reload } = useAsync(() => api.teacher.gradebook(courseId), [courseId])
  if (loading && !book) return <PageSkeleton />
  if (error) return <ErrorState error={error} onRetry={reload} />
  const st = book.stats
  const counts = st.tierCounts || {}
  return (
    <section aria-label={`Marks for ${book.courseTitle}`} className="mt-6">
      <div className="marks-course-head">
        <div>
          <span className="eyebrow">{book.subjectCode}</span>
          <h2>{book.courseTitle}</h2>
        </div>
        <div className="page-actions">
          <Button variant="ghost" size="sm" icon="refresh" onClick={reload} loading={loading}>
            Refresh
          </Button>
          <LinkButton href={`#/teacher/courses/${book.courseId}`} variant="secondary" size="sm" icon="book">
            Course
          </LinkButton>
        </div>
      </div>

      <div className="grid grid-4 mt-4">
        <StatTile label="Students" icon="users" value={st.studentCount} hint={`${st.quizzesSubmitted} quiz submissions`} />
        <StatTile
          label="Class average"
          icon="trendUp"
          value={st.averagePercent === null ? '—' : pct(st.averagePercent)}
          hint={st.medianPercent === null ? 'No answers yet' : `Median student ${pct(st.medianPercent)}`}
        />
        <StatTile label="Top performers" icon="target" value={counts.TOP || 0} hint={`${counts.AVERAGE || 0} average · ${counts.UNCLASSIFIED || 0} not placed`} />
        <StatTile label="Needs support" icon="alert" value={counts.SLOW || 0} hint="Below 50% cumulative" />
      </div>

      <div className="grid grid-2 mt-6">
        <Card title="Score distribution" subtitle="Students by cumulative mark">
          <Distribution histogram={st.histogram} studentCount={st.studentCount} />
        </Card>
        <Card title="Topics across the class" subtitle="Weakest first, from every submitted answer">
          <ClassTopics topics={book.topics} />
        </Card>
      </div>

      <Gradebook book={book} />

      <Card title="Quiz analysis" subtitle="How the class did on each of your quizzes, and the questions most often missed" className="mt-6">
        <QuizAnalysis quizzes={book.quizzes} />
      </Card>
    </section>
  )
}

export default function MarksPage({ query = {} }) {
  const { data, error, loading, reload } = useAsync(() => api.teacher.marks(), [])
  if (loading && !data) return <PageSkeleton />
  if (error) return <ErrorState error={error} onRetry={reload} />

  const courses = data.courses
  const requested = Number(query.course)
  const selected = courses.some((c) => c.courseId === requested)
    ? requested
    : (courses.find((c) => c.studentCount > 0) || courses[0])?.courseId

  return (
    <div className="page page-wide">
      <PageHeader
        eyebrow="Teacher portal"
        title="Marks"
        description={`${plural(data.totalStudents, 'enrolment')} across ${plural(courses.length, 'course')}${data.averagePercent === null ? '' : ` · ${pct(data.averagePercent)} average`}. Pick a course to see its gradebook.`}
      />
      {courses.length === 0 ? (
        <EmptyState icon="book" title="No courses yet" action={<LinkButton href="#/" icon="plus">Create a course</LinkButton>}>
          Marks appear here once you have a course with students.
        </EmptyState>
      ) : (
        <>
          <CourseSwitcher courses={courses} selected={selected} />
          {selected && <CourseMarks key={selected} courseId={selected} />}
        </>
      )}
    </div>
  )
}
