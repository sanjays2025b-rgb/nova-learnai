import { useEffect } from 'react'
import { AuthProvider, useAuth } from './context/AuthContext'
import { CourseProvider } from './context/CourseContext'
import { PUBLIC_ROUTES, TEACHER_ROUTES, navigate, useRoute } from './lib/router'
import Layout from './components/Layout'
import { Button, EmptyState, LinkButton, Spinner } from './components/ui'
import Landing from './pages/Landing'
import AuthPage from './pages/AuthPage'
import MyCourses from './pages/MyCourses'
import CourseHome from './pages/CourseHome'
import CourseOverview from './pages/CourseOverview'
import ModulePage from './pages/ModulePage'
import QuizPage from './pages/QuizPage'
import AttemptPage from './pages/AttemptPage'
import AnalyticsPage from './pages/AnalyticsPage'
import WeakTopicsPage from './pages/WeakTopicsPage'
import PlanPage from './pages/PlanPage'
import AssistantPage from './pages/AssistantPage'
import TeacherHome from './pages/teacher/TeacherHome'
import TeacherCourse from './pages/teacher/TeacherCourse'
import TeacherModule from './pages/teacher/TeacherModule'
import QuizEditor from './pages/teacher/QuizEditor'
import Roster from './pages/teacher/Roster'
import MarksPage from './pages/teacher/MarksPage'
import AiCheckPage from './pages/teacher/AiCheckPage'
import StudentDetail from './pages/teacher/StudentDetail'

function NotFound({ path }) {
  return (
    <div className="page">
      <EmptyState
        icon="compass"
        title="Page not found"
        action={
          <LinkButton href="#/" icon="home">
            Go to my dashboard
          </LinkButton>
        }
      >
        The address {path} doesn't match any page.
      </EmptyState>
    </div>
  )
}

function StudentPage({ route }) {
  const [a, b] = route.params
  switch (route.name) {
    case 'home':
      return <MyCourses />
    case 'courseHome':
      return <CourseHome courseId={a} />
    case 'path':
      return <CourseOverview courseId={a} />
    case 'module':
      return <ModulePage courseId={a} position={b} />
    case 'quiz':
      return <QuizPage quizId={a} />
    case 'attempt':
      return <AttemptPage attemptId={a} />
    case 'analytics':
      return <AnalyticsPage courseId={a} />
    case 'weakTopics':
      return <WeakTopicsPage courseId={a} />
    case 'plan':
      return <PlanPage courseId={a} />
    case 'assistant':
      return <AssistantPage courseId={a} query={route.query} />
    default:
      return <NotFound path={route.path} />
  }
}

function TeacherPage({ route }) {
  const [a, b] = route.params
  switch (route.name) {
    case 'home':
      return <TeacherHome />
    case 'teacherCourse':
      return <TeacherCourse courseId={a} />
    case 'teacherModule':
      return <TeacherModule moduleId={a} />
    case 'teacherQuiz':
      return <QuizEditor quizId={a} />
    case 'teacherAiCheck':
      return <AiCheckPage />
    case 'teacherMarks':
      return <MarksPage query={route.query} />
    case 'teacherStudents':
      return <Roster courseId={a} />
    case 'teacherStudent':
      return <StudentDetail courseId={a} studentId={b} />
    default:
      return <NotFound path={route.path} />
  }
}

function Router() {
  const route = useRoute()
  const { user, status, sessionMessage, retry } = useAuth()
  const isTeacher = user?.role === 'TEACHER'
  const publicRoute = PUBLIC_ROUTES.has(route.name)
  // A page from the other portal (e.g. an old bookmark) sends the user to their own dashboard.
  const wrongPortal = status === 'signedIn' && route.name !== 'home' && route.name !== 'notFound' && !publicRoute
    && TEACHER_ROUTES.has(route.name) !== isTeacher

  useEffect(() => {
    if (status === 'signedOut' && !publicRoute) navigate('/')
    if (status === 'signedIn' && route.name === 'auth') navigate('/')
    if (wrongPortal) navigate('/')
  }, [status, publicRoute, route.name, wrongPortal])

  if (status === 'checking') return <Spinner label="Restoring your session" />
  if (status === 'error') {
    return (
      <div className="page page-narrow">
        <EmptyState icon="alert" title="Can't reach N.O.V.A. LearnAI" action={<Button icon="refresh" onClick={retry}>Try again</Button>}>
          {sessionMessage}
        </EmptyState>
      </div>
    )
  }
  if (status === 'signedOut') {
    if (route.name === 'auth') return <AuthPage role={route.params[0]} mode={route.params[1]} />
    if (route.name === 'home') return <Landing />
    return <Spinner />
  }
  if (route.name === 'auth' || wrongPortal) return <Spinner />

  if (isTeacher) {
    return (
      <Layout route={route}>
        <TeacherPage key={route.path} route={route} />
      </Layout>
    )
  }
  return (
    <CourseProvider>
      <Layout route={route}>
        <StudentPage key={route.path} route={route} />
      </Layout>
    </CourseProvider>
  )
}

export default function App() {
  return (
    <AuthProvider>
      <Router />
    </AuthProvider>
  )
}
