import { useCallback, useEffect, useRef, useState } from 'react'

/**
 * Runs an async loader and tracks { data, error, loading }. Re-runs when deps change.
 * Stale responses from earlier runs are ignored.
 */
export function useAsync(loader, deps) {
  const [state, setState] = useState({ data: null, error: null, loading: true })
  const runId = useRef(0)

  const run = useCallback(() => {
    const id = ++runId.current
    setState((s) => ({ data: s.data, error: null, loading: true }))
    return loader().then(
      (data) => {
        if (id === runId.current) setState({ data, error: null, loading: false })
        return data
      },
      (error) => {
        if (id === runId.current) setState({ data: null, error, loading: false })
      },
    )
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, deps)

  useEffect(() => {
    run()
  }, [run])

  const setData = useCallback((data) => setState({ data, error: null, loading: false }), [])

  return { ...state, reload: run, setData }
}
