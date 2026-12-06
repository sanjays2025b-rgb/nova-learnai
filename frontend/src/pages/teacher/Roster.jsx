import { useMemo, useState } from 'react'
import { api } from '../../lib/api'
import { navigate } from '../../lib/router'
import { useAsync } from '../../lib/useAsync'
import { dateTime, pct, plural } from '../../lib/format'
import Icon from '../../components/Icon'
import { EmptyState, ErrorState, PageHeader, PageSkeleton, StatTile, TierBadge } from '../../components/ui'

const TIER_ORDER = { TOP: 0, AVERAGE: 1, SLOW: 2, UNCLASSIFIED: 3 }
const SORTS = {
  name: (a, b) => a.fullName.localeCompare(b.fullName),
  score: (a, b) => (b.answeredQuestions ? Number(b.cumulativePercent) : -1) - (a.answeredQuestions ? Number(a.cumulativePercent) : -1),
  tier: (a, b) => TIER_ORDER[a.tier] - TIER_ORDER[b.tier] || a.fullName.localeCompare(b.fullName),
  activity: (a, b) => (b.lastActivityAt || '').localeCompare(a.lastActivityAt || ''),
}

function SortHeader({ id, sort, setSort, children, className }) {
  const active = sort === id
  return (
    <th className={className} aria-sort={active ? 'descending' : 'none'}>
      <button type="button" className={`th-sort ${active ? 'th-sort-active' : ''}`} onClick={() => setSort(id)}>
        {children}
        {active && <Icon name="arrowRight" size={12} className="rot-90" />}
      </button>
    </th>
  )
}

export default function Roster({ courseId }) {
  const { data, error, loading, reload } = useAsync(() => api.teacher.roster(courseId), [courseId])
  const [sort, setSort] = useState('name')
  const [filter, setFilter] = useState('ALL')
  const rows = useMemo(() => {
    if (!data) return []
    const list = filter === 'ALL' ? data.students : data.students.filter((s) => s.tier === filter)
    return [...list].sort(SORTS[sort])
  }, [data, sort, filter])

  if (loading && !data) return <PageSkeleton />
  if (error)
    return (
      <div className="page">
        <PageHeader back={{ href: `#/teacher/courses/${courseId}`, label: 'Course' }} title="Students" />
        <ErrorState error={error} onRetry={reload} />
      </div>
    )

  const st = data.stats
  const counts = st.tierCounts || {}

  return (
    <div className="page page-wide">
      <PageHeader
        back={{ href: `#/teacher/courses/${courseId}`, label: `${data.subjectCode} · ${data.courseTitle}` }}
        eyebrow="Students & marks"
        title={data.courseTitle}
        description="Cumulative marks count every answer a student has submitted in this course, across all modules."
      />

      <div className="grid grid-4">
        <StatTile label="Students" icon="users" value={st.studentCount} hint={`${st.quizzesSubmitted} quiz submissions`} />
        <StatTile
          label="Class average"
          icon="trendUp"
          value={st.averagePercent === null ? '—' : pct(st.averagePercent)}
          hint="Mean of students’ cumulative scores"
        />
        <StatTile label="Placed" icon="target" value={st.studentCount - (counts.UNCLASSIFIED || 0)} hint={`${counts.UNCLASSIFIED || 0} still on Module 1`} />
        <StatTile label="Needs support" icon="alert" value={counts.SLOW || 0} hint="Below 50% cumulative" />
      </div>

      {data.students.length === 0 ? (
        <EmptyState icon="users" title="No students yet">
          Share your teacher code and the subject code {data.subjectCode}. Students appear here once they join.
        </EmptyState>
      ) : (
        <div className="card mt-6">
          <div className="table-toolbar">
            <div className="segmented" role="tablist" aria-label="Filter by level">
              {['ALL', 'TOP', 'AVERAGE', 'SLOW', 'UNCLASSIFIED'].map((t) => (
                <button key={t} type="button" role="tab" aria-selected={filter === t} className={filter === t ? 'active' : ''} onClick={() => setFilter(t)}>
                  {t === 'ALL' ? `All (${st.studentCount})` : `${t === 'UNCLASSIFIED' ? 'Not placed' : t.charAt(0) + t.slice(1).toLowerCase()} (${counts[t] || 0})`}
                </button>
              ))}
            </div>
          </div>
          <div className="table-wrap">
            <table className="table roster-table">
              <thead>
                <tr>
                  <SortHeader id="name" sort={sort} setSort={setSort}>
                    Student
                  </SortHeader>
                  <SortHeader id="tier" sort={sort} setSort={setSort}>
                    Level
                  </SortHeader>
                  <SortHeader id="score" sort={sort} setSort={setSort} className="num">
                    Cumulative
                  </SortHeader>
                  <th className="num">Quizzes</th>
                  <th className="num">Modules done</th>
                  <th>Weak topics</th>
                  <SortHeader id="activity" sort={sort} setSort={setSort}>
                    Last activity
                  </SortHeader>
                </tr>
              </thead>
              <tbody>
                {rows.map((s) => (
                  <tr key={s.studentId} className="row-link" onClick={() => navigate(`/teacher/courses/${courseId}/students/${s.studentId}`)}>
                    <td>
                      <a href={`#/teacher/courses/${courseId}/students/${s.studentId}`} onClick={(e) => e.stopPropagation()}>
                        <strong>{s.fullName}</strong>
                      </a>
                      <span className="muted small block">@{s.username}</span>
                    </td>
                    <td>
                      <TierBadge tier={s.tier} />
                    </td>
                    <td className="num">
                      {s.answeredQuestions ? (
                        <>
                          <strong>{pct(s.cumulativePercent)}</strong>
                          <span className="muted small block">
                            {s.correctAnswers}/{s.answeredQuestions}
                          </span>
                        </>
                      ) : (
                        <span className="muted">—</span>
                      )}
                    </td>
                    <td className="num">{s.quizzesSubmitted}</td>
                    <td className="num">{s.modulesCompleted}/5</td>
                    <td>
                      {s.weakTopics.length ? (
                        <span className="small">{s.weakTopics.slice(0, 3).join(', ')}{s.weakTopics.length > 3 && ` +${s.weakTopics.length - 3}`}</span>
                      ) : (
                        <span className="muted small">None</span>
                      )}
                    </td>
                    <td className="small">{s.lastActivityAt ? dateTime(s.lastActivityAt) : <span className="muted">Joined {dateTime(s.enrolledAt)}</span>}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {rows.length === 0 && <p className="muted center-text">No students at this level.</p>}
          <p className="muted small table-foot">{plural(rows.length, 'student')} shown. Click a row for the full breakdown.</p>
        </div>
      )}
    </div>
  )
}
