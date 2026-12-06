import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react'
import { api } from '../lib/api'

const CourseContext = createContext(null)
const ACTIVE_KEY = 'capilearn.activeCourse'

function readActive() {
  try {
    return Number(localStorage.getItem(ACTIVE_KEY)) || null
  } catch {
    return null
  }
}

/** The student's joined courses, and which one the navigation is pointed at. */
export function CourseProvider({ children }) {
  const [courses, setCourses] = useState(null)
  const [error, setError] = useState(null)
  const [activeId, setActiveId] = useState(readActive)

  const fetchCourses = useCallback(
    () =>
      api.myCourses().then(
        (list) => {
          setError(null)
          setCourses(list)
        },
        (err) => setError(err),
      ),
    [],
  )

  useEffect(() => {
    fetchCourses()
  }, [fetchCourses])

  const reload = useCallback(() => {
    setError(null)
    setCourses(null)
    return fetchCourses()
  }, [fetchCourses])

  const setActive = useCallback((id) => {
    if (!id) return
    setActiveId((current) => {
      if (current === id) return current
      try {
        localStorage.setItem(ACTIVE_KEY, String(id))
      } catch {
        // storage unavailable: the choice lasts for this tab only
      }
      return id
    })
  }, [])

  const join = useCallback(
    async (teacherCode, subjectCode) => {
      const course = await api.join(teacherCode, subjectCode)
      setCourses((list) => [course, ...(list || []).filter((c) => c.id !== course.id)])
      setActive(course.id)
      return course
    },
    [setActive],
  )

  /** Updates the tier shown in navigation after a submission reclassifies the student. */
  const updateTier = useCallback((courseId, tier) => {
    setCourses((list) => (list || []).map((c) => (c.id === courseId ? { ...c, tier } : c)))
  }, [])

  const value = useMemo(() => {
    const list = courses || []
    const activeCourse = list.find((c) => c.id === activeId) || null
    return {
      courses,
      error,
      loading: courses === null && !error,
      activeCourse,
      setActive,
      reload,
      join,
      updateTier,
    }
  }, [courses, error, activeId, setActive, reload, join, updateTier])

  return <CourseContext.Provider value={value}>{children}</CourseContext.Provider>
}

// eslint-disable-next-line react/only-export-components
export function useCourses() {
  const ctx = useContext(CourseContext)
  if (!ctx) throw new Error('useCourses must be used inside CourseProvider')
  return ctx
}
