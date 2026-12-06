// Thin client for the N.O.V.A. LearnAI REST API.
// Every response uses the envelope { success, data, error: { code, message, fieldErrors } }.

const BASE_URL = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/$/, '')
const TOKEN_KEY = 'capilearn.token'

export class ApiError extends Error {
  constructor(status, code, message, fieldErrors = {}) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.fieldErrors = fieldErrors || {}
  }
}

let unauthorizedHandler = null

/** Called when the server rejects the session (401), so the app can return to sign-in. */
export function onUnauthorized(handler) {
  unauthorizedHandler = handler
}

export function getToken() {
  try {
    return localStorage.getItem(TOKEN_KEY)
  } catch {
    return null
  }
}

export function setToken(token) {
  try {
    if (token) localStorage.setItem(TOKEN_KEY, token)
    else localStorage.removeItem(TOKEN_KEY)
  } catch {
    // storage unavailable (private mode); the session lasts for this tab only
  }
}

function authHeaders() {
  const headers = { Accept: 'application/json' }
  const token = getToken()
  if (token) headers.Authorization = `Bearer ${token}`
  return headers
}

async function send(method, path, { json, form } = {}) {
  const headers = authHeaders()
  let body
  if (json !== undefined) {
    headers['Content-Type'] = 'application/json'
    body = JSON.stringify(json)
  } else if (form) {
    body = form // the browser sets the multipart boundary
  }
  try {
    return await fetch(`${BASE_URL}${path}`, { method, headers, body })
  } catch {
    throw new ApiError(0, 'NETWORK_ERROR', 'Cannot reach the N.O.V.A. LearnAI server. Check that the backend is running.')
  }
}

async function unwrap(response, hadToken) {
  let payload = null
  const text = await response.text()
  if (text) {
    try {
      payload = JSON.parse(text)
    } catch {
      throw new ApiError(response.status, 'BAD_RESPONSE', `Unexpected response from server (HTTP ${response.status}).`)
    }
  }
  if (!response.ok || !payload?.success) {
    const err = payload?.error
    const apiError = new ApiError(
      response.status,
      err?.code || 'HTTP_' + response.status,
      err?.message || `Request failed (HTTP ${response.status}).`,
      err?.fieldErrors,
    )
    if (response.status === 401 && hadToken && unauthorizedHandler) unauthorizedHandler(apiError)
    throw apiError
  }
  return payload.data
}

async function request(method, path, body) {
  const hadToken = !!getToken()
  return unwrap(await send(method, path, { json: body }), hadToken)
}

async function upload(path, file, title) {
  const form = new FormData()
  form.append('file', file)
  if (title) form.append('title', title)
  const hadToken = !!getToken()
  return unwrap(await send('POST', path, { form }), hadToken)
}

/** Downloads a protected file and hands it to the browser's save dialog. */
async function download(path, fallbackName) {
  const hadToken = !!getToken()
  const response = await send('GET', path)
  if (!response.ok) return unwrap(response, hadToken)
  const disposition = response.headers.get('Content-Disposition') || ''
  const match = disposition.match(/filename\*=UTF-8''([^;]+)/i) || disposition.match(/filename="?([^";]+)"?/i)
  const name = match ? decodeURIComponent(match[1]) : fallbackName
  const url = URL.createObjectURL(await response.blob())
  const link = document.createElement('a')
  link.href = url
  link.download = name || 'download'
  document.body.appendChild(link)
  link.click()
  link.remove()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

const q = encodeURIComponent

/**
 * Sends a chat message and reads the reply while it is written. Asks for NDJSON (one JSON event per line), which
 * passes through tunnels and proxies that hold back Server-Sent Events, and still understands SSE.
 * Calls handlers.onStart / onDelta / onDone / onError. Pass an AbortSignal to stop.
 * Errors found before streaming starts (validation, offline AI) are thrown as ApiError.
 */
async function streamChat(body, handlers, signal, path = '/api/student/assistant/chat') {
  const hadToken = !!getToken()
  const headers = authHeaders()
  headers['Content-Type'] = 'application/json'
  headers.Accept = 'application/x-ndjson, text/event-stream;q=0.9, application/json;q=0.5'
  let response
  try {
    response = await fetch(`${BASE_URL}${path}`, { method: 'POST', headers, body: JSON.stringify(body), signal })
  } catch (err) {
    if (err?.name === 'AbortError') throw err
    throw new ApiError(0, 'NETWORK_ERROR', 'Cannot reach the N.O.V.A. LearnAI server. Check that the backend is running.')
  }
  const type = response.headers.get('Content-Type') || ''
  const ndjson = type.includes('application/x-ndjson')
  if (!response.ok || !(ndjson || type.includes('text/event-stream'))) {
    await unwrap(response, hadToken)
    throw new ApiError(response.status, 'BAD_RESPONSE', 'Unexpected response from the assistant.')
  }
  const emit = (name, payload) => {
    if (name === 'start') handlers.onStart?.(payload)
    else if (name === 'delta') handlers.onDelta?.(payload.text)
    else if (name === 'done') handlers.onDone?.(payload.message)
    else if (name === 'error') handlers.onError?.(new ApiError(503, payload.code, payload.message))
  }
  const dispatchSse = (block) => {
    let name = 'message'
    const data = []
    for (const line of block.split('\n')) {
      if (line.startsWith('event:')) name = line.slice(6).trim()
      else if (line.startsWith('data:')) data.push(line.slice(5).replace(/^ /, ''))
    }
    if (data.length) emit(name, JSON.parse(data.join('\n')))
  }
  const dispatchLine = (line) => {
    if (!line.trim()) return
    const { event, data } = JSON.parse(line)
    emit(event, data)
  }
  const separator = ndjson ? '\n' : '\n\n'
  const dispatch = ndjson ? dispatchLine : dispatchSse
  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  for (;;) {
    const { value, done } = await reader.read()
    if (done) break
    buffer += decoder.decode(value, { stream: true }).replace(/\r\n/g, '\n')
    let end
    while ((end = buffer.indexOf(separator)) >= 0) {
      dispatch(buffer.slice(0, end))
      buffer = buffer.slice(end + separator.length)
    }
  }
  if (buffer.trim()) dispatch(buffer)
}

export const api = {
  // auth
  register: (body) => request('POST', '/api/auth/register', body),
  login: (body) => request('POST', '/api/auth/login', body),
  authOptions: () => request('GET', '/api/auth/options'),
  me: () => request('GET', '/api/auth/me'),

  // student: courses
  myCourses: () => request('GET', '/api/student/courses'),
  teacherCourses: (teacherCode) => request('GET', `/api/student/teachers/${q(teacherCode)}/courses`),
  join: (teacherCode, subjectCode) => request('POST', '/api/student/enrollments', { teacherCode, subjectCode }),
  overview: (courseId) => request('GET', `/api/student/courses/${courseId}/overview`),
  module: (courseId, position) => request('GET', `/api/student/courses/${courseId}/modules/${position}`),
  regenerateModule: (courseId, position) => request('POST', `/api/student/courses/${courseId}/modules/${position}/personalization`),
  downloadMaterial: (materialId, name) => download(`/api/student/materials/${materialId}/file`, name),
  analytics: (courseId) => request('GET', `/api/student/courses/${courseId}/analytics`),
  weakTopics: (courseId) => request('GET', `/api/student/courses/${courseId}/weak-topics`),
  recommendations: (courseId) => request('GET', `/api/student/courses/${courseId}/recommendations`),
  attempts: (courseId) => request('GET', `/api/student/courses/${courseId}/attempts`),

  // student: quizzes
  quiz: (quizId) => request('GET', `/api/student/quizzes/${quizId}`),
  submitQuiz: (quizId, answers) => request('POST', `/api/student/quizzes/${quizId}/submissions`, { answers }),
  attempt: (attemptId) => request('GET', `/api/student/attempts/${attemptId}`),

  // student: interactive assistant
  conversation: (courseId, conversationId) =>
    request('GET', `/api/student/assistant/conversation?courseId=${q(courseId)}${conversationId ? `&conversationId=${q(conversationId)}` : ''}`),
  streamChat,
  practice: (body) => request('POST', '/api/student/assistant/practice', body),
  answerPractice: (messageId, optionIndex) => request('POST', `/api/student/assistant/practice/${messageId}/answer`, { optionIndex }),

  // student: assistant (one-shot questions)
  assistantStatus: () => request('GET', '/api/student/assistant/status'),
  assistantHistory: (courseId) => request('GET', `/api/student/assistant/messages?courseId=${q(courseId)}`),
  assistantTopics: (courseId) => request('GET', `/api/student/assistant/topics?courseId=${q(courseId)}`),
  ask: (body) => request('POST', '/api/student/assistant/messages', body),

  // teacher
  teacher: {
    courses: () => request('GET', '/api/teacher/courses'),
    assistantStatus: () => request('GET', '/api/teacher/assistant/status'),
    streamAssistant: (body, handlers, signal) => streamChat(body, handlers, signal, '/api/teacher/assistant/chat'),
    createCourse: (body) => request('POST', '/api/teacher/courses', body),
    course: (id) => request('GET', `/api/teacher/courses/${id}`),
    updateCourse: (id, body) => request('PUT', `/api/teacher/courses/${id}`, body),
    publish: (id) => request('POST', `/api/teacher/courses/${id}/publish`),
    unpublish: (id) => request('POST', `/api/teacher/courses/${id}/unpublish`),
    deleteCourse: (id) => request('DELETE', `/api/teacher/courses/${id}`),

    module: (id) => request('GET', `/api/teacher/modules/${id}`),
    updateModule: (id, body) => request('PUT', `/api/teacher/modules/${id}`, body),
    addNote: (moduleId, body) => request('POST', `/api/teacher/modules/${moduleId}/notes`, body),
    uploadFile: (moduleId, file, title) => upload(`/api/teacher/modules/${moduleId}/files`, file, title),
    updateNote: (materialId, body) => request('PUT', `/api/teacher/materials/${materialId}`, body),
    renameMaterial: (materialId, title) => request('PATCH', `/api/teacher/materials/${materialId}`, { title }),
    deleteMaterial: (materialId) => request('DELETE', `/api/teacher/materials/${materialId}`),
    downloadMaterial: (materialId, name) => download(`/api/teacher/materials/${materialId}/file`, name),

    createQuiz: (moduleId, title) => request('POST', `/api/teacher/modules/${moduleId}/quizzes`, { title }),
    generateQuiz: (moduleId, body) => request('POST', `/api/teacher/modules/${moduleId}/quizzes/generate`, body),
    quiz: (id) => request('GET', `/api/teacher/quizzes/${id}`),
    updateQuiz: (id, body) => request('PUT', `/api/teacher/quizzes/${id}`, body),
    publishQuiz: (id) => request('POST', `/api/teacher/quizzes/${id}/publish`),
    unpublishQuiz: (id) => request('POST', `/api/teacher/quizzes/${id}/unpublish`),
    deleteQuiz: (id) => request('DELETE', `/api/teacher/quizzes/${id}`),

    roster: (courseId) => request('GET', `/api/teacher/courses/${courseId}/students`),
    marks: () => request('GET', '/api/teacher/marks'),
    aiCheck: () => request('GET', '/api/teacher/ai-check'),
    startAiCheck: (models) => request('POST', '/api/teacher/ai-check', { models }),
    aiCheckRun: (id) => request('GET', `/api/teacher/ai-check/runs/${id}`),
    gradebook: (courseId) => request('GET', `/api/teacher/courses/${courseId}/gradebook`),
    student: (courseId, studentId) => request('GET', `/api/teacher/courses/${courseId}/students/${studentId}`),
  },
}
