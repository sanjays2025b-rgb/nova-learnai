import { useState } from 'react'
import { passedCount, runPython, TIME_LIMIT_MS, usePythonStatus } from '../lib/python'
import CodeEditor from './CodeEditor'
import Icon from './Icon'
import { Button } from './ui'

/** Pass/fail list for a run of the tests. */
export function TestResults({ result, tests }) {
  if (!result) {
    return (
      <ul className="code-tests">
        {tests.map((t) => (
          <li key={t.label} className="code-test">
            <span className="code-test-mark code-test-mark-pending" aria-hidden />
            <span>
              <strong>{t.label}</strong>
              <code className="code-test-code">{t.code}</code>
            </span>
          </li>
        ))}
      </ul>
    )
  }
  return (
    <ul className="code-tests">
      {result.tests.map((t, i) => (
        <li key={`${t.label}-${i}`} className={`code-test ${t.passed ? 'code-test-pass' : 'code-test-fail'}`}>
          <span className="code-test-mark" aria-hidden>
            <Icon name={t.passed ? 'check' : 'x'} size={14} strokeWidth={2.6} />
          </span>
          <span>
            <strong>{t.label}</strong>
            <span className="sr-only">{t.passed ? ' passed' : ' failed'}</span>
            {tests[i] && <code className="code-test-code">{tests[i].code}</code>}
            {!t.passed && t.message && <span className="code-test-message">{t.message}</span>}
          </span>
        </li>
      ))}
    </ul>
  )
}

/**
 * A coding question: the student edits code and runs the tests in their own browser.
 * value = { code, result, ranCode } where result belongs to ranCode (the code as it was when last run).
 */
export default function CodeQuestion({ question, value, onChange }) {
  const status = usePythonStatus()
  const [running, setRunning] = useState(false)
  const code = value?.code ?? question.starterCode ?? ''
  const result = value?.result || null
  const stale = result && value.ranCode !== code
  const passed = passedCount(result)
  const total = question.tests.length

  const run = async () => {
    setRunning(true)
    try {
      const r = await runPython(code, question.tests)
      onChange({ code, result: r, ranCode: code })
    } finally {
      setRunning(false)
    }
  }

  return (
    <div className="code-question">
      <div className="code-toolbar">
        <span className="muted small">
          <Icon name="play" size={13} /> Python · runs in your browser · {TIME_LIMIT_MS / 1000}-second limit
        </span>
        <button type="button" className="link-button small" onClick={() => onChange({ code: question.starterCode || '', result: null, ranCode: null })}>
          Reset code
        </button>
      </div>
      <CodeEditor value={code} onChange={(next) => onChange({ ...value, code: next })} rows={Math.min(18, Math.max(8, code.split('\n').length + 2))} />
      <div className="code-run">
        <Button icon="play" onClick={run} loading={running} disabled={running}>
          {running && status !== 'ready' ? 'Loading Python…' : 'Run tests'}
        </Button>
        {result && !stale && (
          <span className={`code-score ${passed === total ? 'code-score-pass' : 'code-score-fail'}`} role="status">
            {passed} of {total} tests passed
          </span>
        )}
        {stale && <span className="muted small">You changed the code since the last run. Run the tests again.</span>}
        {!result && status === 'loading' && <span className="muted small">Python is loading (first time only)…</span>}
      </div>
      {result?.error && (
        <div className="code-error" role="alert">
          <Icon name="alert" size={15} /> {result.error}
        </div>
      )}
      <h4 className="code-section-title">Tests</h4>
      <TestResults result={stale ? null : result} tests={question.tests} />
      {result?.stdout ? (
        <>
          <h4 className="code-section-title">Printed output</h4>
          <pre className="code-output">{result.stdout}</pre>
        </>
      ) : null}
    </div>
  )
}
