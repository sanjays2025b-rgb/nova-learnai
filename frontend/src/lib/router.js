// Minimal hash router: no dependency, works from any static host.
import { useEffect, useState } from 'react'

const ROUTES = [
  // public
  ['home', /^\/?$/],
  ['auth', /^\/(student|teacher)\/(login|register)$/],

  // student portal
  ['courseHome', /^\/courses\/(\d+)$/],
  ['path', /^\/courses\/(\d+)\/path$/],
  ['module', /^\/courses\/(\d+)\/modules\/(\d+)$/],
  ['analytics', /^\/courses\/(\d+)\/analytics$/],
  ['weakTopics', /^\/courses\/(\d+)\/weak-topics$/],
  ['plan', /^\/courses\/(\d+)\/plan$/],
  ['assistant', /^\/courses\/(\d+)\/assistant$/],
  ['quiz', /^\/quizzes\/(\d+)$/],
  ['attempt', /^\/attempts\/(\d+)$/],

  // teacher portal
  ['teacherMarks', /^\/teacher\/marks$/],
  ['teacherAiCheck', /^\/teacher\/ai-check$/],
  ['teacherCourse', /^\/teacher\/courses\/(\d+)$/],
  ['teacherStudents', /^\/teacher\/courses\/(\d+)\/students$/],
  ['teacherStudent', /^\/teacher\/courses\/(\d+)\/students\/(\d+)$/],
  ['teacherModule', /^\/teacher\/modules\/(\d+)$/],
  ['teacherQuiz', /^\/teacher\/quizzes\/(\d+)$/],
]

export const PUBLIC_ROUTES = new Set(['home', 'auth'])
export const TEACHER_ROUTES = new Set(['teacherMarks', 'teacherAiCheck', 'teacherCourse', 'teacherStudents', 'teacherStudent', 'teacherModule', 'teacherQuiz'])

export function parseHash(hash) {
  const raw = (hash || '').replace(/^#/, '')
  const [path, queryString = ''] = raw.split('?')
  const query = Object.fromEntries(new URLSearchParams(queryString))
  for (const [name, pattern] of ROUTES) {
    const match = path.match(pattern)
    if (match) return { name, params: match.slice(1).map((p) => (/^\d+$/.test(p) ? Number(p) : p)), query, path }
  }
  return { name: 'notFound', params: [], query, path }
}

export function navigate(path) {
  if (window.location.hash !== '#' + path) window.location.hash = path
}

export function useRoute() {
  const [route, setRoute] = useState(() => parseHash(window.location.hash))
  useEffect(() => {
    const onChange = () => {
      setRoute(parseHash(window.location.hash))
      window.scrollTo({ top: 0 })
    }
    window.addEventListener('hashchange', onChange)
    return () => window.removeEventListener('hashchange', onChange)
  }, [])
  return route
}
