// Runs Python for coding exercises in a Web Worker (see pythonWorker.js), with a time limit.
import { useSyncExternalStore } from 'react'

export const TIME_LIMIT_MS = 5000

let worker = null
let status = 'idle' // idle | loading | ready | unavailable
let statusMessage = null
let readyWaiters = []
const listeners = new Set()
const pending = new Map()
let nextId = 1

function setStatus(next, message = null) {
  status = next
  statusMessage = message
  listeners.forEach((fn) => fn(status))
  if (next === 'ready' || next === 'unavailable') {
    readyWaiters.forEach((resolve) => resolve())
    readyWaiters = []
  }
}

function start() {
  if (worker) return worker
  setStatus('loading')
  worker = new Worker(new URL('./pythonWorker.js', import.meta.url), { type: 'module' })
  worker.onmessage = (event) => {
    const msg = event.data
    if (msg.type === 'ready') return setStatus('ready')
    if (msg.type === 'unavailable') return setStatus('unavailable', msg.message)
    const job = pending.get(msg.id)
    if (!job) return
    pending.delete(msg.id)
    clearTimeout(job.timer)
    if (msg.type === 'result') job.resolve(msg.result)
    else job.resolve(failure(job.tests, `Python could not run your code: ${msg.message}`))
  }
  worker.onerror = () => setStatus('unavailable', 'The Python runner stopped unexpectedly.')
  return worker
}

function stop() {
  worker?.terminate()
  worker = null
  status = 'idle'
  // Anything still waiting on the old worker gets a clear answer instead of hanging.
  for (const [id, job] of pending) {
    clearTimeout(job.timer)
    job.resolve(failure(job.tests, 'Stopped because another run took too long. Run it again.'))
    pending.delete(id)
  }
}

function failure(tests, message) {
  return {
    stdout: '',
    error: message,
    tests: (tests || []).map((t) => ({ label: t.label, passed: false, message: 'Not run.' })),
  }
}

/** Starts loading Python in the background, e.g. when a quiz with coding questions opens. */
export function preloadPython() {
  start()
}

function whenSettled() {
  if (status === 'ready' || status === 'unavailable') return Promise.resolve()
  return new Promise((resolve) => readyWaiters.push(resolve))
}

/**
 * Runs code and then each test ({ label, code }) and resolves with { stdout, error, tests: [{ label, passed, message }] }.
 * Never rejects: problems come back as an error message with every test failed.
 */
export async function runPython(code, tests) {
  start()
  await whenSettled()
  if (status === 'unavailable') {
    const why = statusMessage ? ` (${statusMessage})` : ''
    stop()
    return failure(tests, `Python could not be loaded in this browser${why}. Check the internet connection and try again.`)
  }
  const id = nextId++
  return new Promise((resolve) => {
    const timer = setTimeout(() => {
      pending.delete(id)
      // The only way to stop a runaway loop is to end the worker; Python reloads for the next run.
      stop()
      resolve(
        failure(tests, `Stopped after ${TIME_LIMIT_MS / 1000} seconds. Is there a loop that never ends?`),
      )
    }, TIME_LIMIT_MS)
    pending.set(id, { resolve, timer, tests })
    worker.postMessage({ id, code, tests })
  })
}

function subscribe(listener) {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

/** 'idle' | 'loading' | 'ready' | 'unavailable', updated as Python loads. */
export function usePythonStatus() {
  return useSyncExternalStore(subscribe, () => status)
}

export function passedCount(result) {
  return result ? result.tests.filter((t) => t.passed).length : 0
}
