import { useEffect, useState } from 'react'
import { useAuth } from '../context/AuthContext'
import { useCourses } from '../context/CourseContext'
import { initials } from '../lib/format'
import Icon from './Icon'
import { CopyCode, TierBadge } from './ui'
import AssistantLauncher from './AssistantLauncher'
import TeacherAssistantLauncher from './TeacherAssistant'
import ThemeToggle from './ThemeToggle'

const COURSE_ROUTES = new Set(['courseHome', 'path', 'module', 'analytics', 'weakTopics', 'plan', 'assistant'])

function NavItem({ href, icon, label, active, disabled }) {
  if (disabled) {
    return (
      <span className="nav-item nav-item-disabled" title="Join a course first">
        <Icon name={icon} size={18} />
        <span>{label}</span>
      </span>
    )
  }
  return (
    <a href={href} className={`nav-item ${active ? 'nav-item-active' : ''}`} aria-current={active ? 'page' : undefined}>
      <Icon name={icon} size={18} />
      <span>{label}</span>
    </a>
  )
}

function StudentNav({ route }) {
  const { courses, activeCourse, setActive } = useCourses()
  const routeCourseId = COURSE_ROUTES.has(route.name) ? route.params[0] : null

  useEffect(() => {
    if (routeCourseId) setActive(routeCourseId)
  }, [routeCourseId, setActive])

  const course = activeCourse || (courses && courses.length === 1 ? courses[0] : null)
  const cid = course?.id
  const base = cid ? `#/courses/${cid}` : null
  const r = route.name
  const nav = [
    { href: `${base}`, icon: 'home', label: 'Course home', active: r === 'courseHome' },
    { href: `${base}/path`, icon: 'layers', label: 'Modules', active: ['path', 'module', 'quiz', 'attempt'].includes(r) },
    { href: `${base}/analytics`, icon: 'chart', label: 'My marks', active: r === 'analytics' },
    { href: `${base}/weak-topics`, icon: 'target', label: 'Weak topics', active: r === 'weakTopics' },
    { href: `${base}/plan`, icon: 'compass', label: 'Study plan', active: r === 'plan' },
    { href: `${base}/assistant`, icon: 'sparkles', label: 'AI study assistant', active: r === 'assistant' },
  ]

  return (
    <>
      <nav className="nav" aria-label="Main">
        <NavItem href="#/" icon="book" label="My courses" active={r === 'home'} />
      </nav>
      {course ? (
        <>
          <div className="sidebar-course">
            <span className="sidebar-course-label">
              {course.subjectCode} · {course.teacherName}
            </span>
            <span className="sidebar-course-title">{course.title}</span>
            <TierBadge tier={course.tier} />
          </div>
          <nav className="nav" aria-label="Course">
            {nav.map((item) => (
              <NavItem key={item.label} {...item} />
            ))}
          </nav>
        </>
      ) : (
        <p className="sidebar-hint">Join a course with your teacher’s code to see your modules here.</p>
      )}
    </>
  )
}

function TeacherNav({ route, user }) {
  const r = route.name
  return (
    <>
      <div className="sidebar-course">
        <span className="sidebar-course-label">Your teacher code</span>
        <CopyCode value={user.teacherCode} dark />
        <span className="sidebar-course-label">Share it with the subject code of a course.</span>
      </div>
      <nav className="nav" aria-label="Main">
        <NavItem href="#/" icon="book" label="My courses" active={r === 'home' || r === 'teacherCourse' || r === 'teacherModule' || r === 'teacherQuiz'} />
        <NavItem href="#/teacher/marks" icon="chart" label="Marks" active={r === 'teacherMarks'} />
        <NavItem href="#/teacher/ai-check" icon="sparkles" label="AI check" active={r === 'teacherAiCheck'} />
        {(r === 'teacherStudents' || r === 'teacherStudent') && (
          <NavItem href={`#/teacher/courses/${route.params[0]}/students`} icon="users" label="Students" active />
        )}
      </nav>
    </>
  )
}

export default function Layout({ route, children }) {
  const { user, signOut } = useAuth()
  const [open, setOpen] = useState(false)
  const isTeacher = user?.role === 'TEACHER'

  return (
    <div className={`shell ${open ? 'shell-nav-open' : ''}`}>
      <aside className="sidebar" onClick={() => setOpen(false)}>
        <a href="#/" className="brand">
          <span className="brand-mark" aria-hidden>
            N
          </span>
          <span className="brand-name">
            N.O.V.A.<span className="brand-accent"> LearnAI</span>
          </span>
        </a>
        <span className="portal-chip">
          <Icon name={isTeacher ? 'school' : 'cap'} size={14} /> {isTeacher ? 'Teacher portal' : 'Student portal'}
        </span>

        {isTeacher ? <TeacherNav route={route} user={user} /> : <StudentNav route={route} />}

        <div className="sidebar-footer">
          <div className="user-chip">
            <span className="avatar" aria-hidden>
              {initials(user?.fullName)}
            </span>
            <span className="user-meta">
              <span className="user-name">{user?.fullName}</span>
              <span className="user-email">@{user?.username}</span>
            </span>
          </div>
          <ThemeToggle className="theme-toggle-compact" />
          <button type="button" className="icon-button" onClick={() => signOut()} title="Sign out" aria-label="Sign out">
            <Icon name="logout" size={18} />
          </button>
        </div>
      </aside>

      <div className="main">
        <div className="topbar">
          <button type="button" className="icon-button" onClick={() => setOpen((o) => !o)} aria-label="Open navigation">
            <Icon name="menu" size={20} />
          </button>
          <a href="#/" className="brand brand-small">
            <span className="brand-mark" aria-hidden>
              N
            </span>
            <span className="brand-name">
              N.O.V.A.<span className="brand-accent"> LearnAI</span>
            </span>
          </a>
        </div>
        {open && <div className="scrim" onClick={() => setOpen(false)} aria-hidden />}
        <main id="content">{children}</main>
        {isTeacher ? <TeacherAssistantLauncher route={route} /> : <AssistantLauncher route={route} />}
      </div>
    </div>
  )
}
