// Runs students' Python in a Web Worker with Pyodide (Python compiled to WebAssembly), so it can't freeze the page
// and can be stopped at any time by terminating the worker. Nothing here reaches the server.
//
// Pyodide is loaded from the first source that works: by default the jsDelivr CDN (fast and cached), then the copy
// bundled with the app in /pyodide/. VITE_PYODIDE_URLS (comma-separated) overrides the order.

const VERSION = '314.0.8'
const SOURCES = (import.meta.env.VITE_PYODIDE_URLS || `https://cdn.jsdelivr.net/npm/pyodide@${VERSION}/,/pyodide/`)
  .split(',')
  .map((s) => s.trim())
  .filter(Boolean)
const SOURCE_TIMEOUT_MS = 20000

// The test harness. Student code runs once with print() captured; each test then runs in a copy of the
// resulting names and passes if it raises nothing. Tests can call output() to see what has been printed so far
// (by the code itself and during that test). The output shown to the student is everything printed.
const HARNESS = `
import builtins, contextlib, io, json, traceback

def _capi_error(e, filename):
    line = None
    for frame in traceback.extract_tb(e.__traceback__):
        if frame.filename == filename:
            line = frame.lineno
    where = f" (line {line})" if line else ""
    text = str(e)
    return f"{type(e).__name__}{where}" + (f": {text}" if text else "")

def _capi_no_input(*args, **kwargs):
    raise EOFError("input() can't be used in these exercises; put the values in your code instead.")

def _capi_run(student_code, tests_json, max_output=10000):
    tests = json.loads(tests_json)
    out = io.StringIO()
    names = {"__name__": "__main__", "input": _capi_no_input}
    error = None
    try:
        compiled = compile(student_code, "<your code>", "exec")
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(out):
            exec(compiled, names)
    except SyntaxError as e:
        error = f"{type(e).__name__} (line {e.lineno}): {e.msg}"
    except BaseException as e:
        error = _capi_error(e, "<your code>")
    printed = out.getvalue()
    everything = [printed]
    results = []
    for t in tests:
        if error is not None:
            results.append({"label": t["label"], "passed": False, "message": "Not run: your code stopped with an error."})
            continue
        env = dict(names)
        test_out = io.StringIO()
        # output() = what your code printed at the top level plus what it has printed so far in this test.
        env["output"] = lambda test_out=test_out: printed + test_out.getvalue()
        try:
            with contextlib.redirect_stdout(test_out), contextlib.redirect_stderr(test_out):
                exec(compile(t["code"], "<test>", "exec"), env)
            results.append({"label": t["label"], "passed": True, "message": ""})
        except AssertionError as e:
            last = (t["code"].strip().splitlines() or [""])[-1][:200]
            results.append({"label": t["label"], "passed": False, "message": str(e) or f"This check was not true: {last}"})
        except BaseException as e:
            results.append({"label": t["label"], "passed": False, "message": _capi_error(e, "<test>")})
        everything.append(test_out.getvalue())
    printed = "".join(everything)
    if len(printed) > max_output:
        printed = printed[:max_output] + "\\n... (output cut off)"
    return json.dumps({"stdout": printed, "error": error, "tests": results})
`

function withTimeout(promise, ms, what) {
  return Promise.race([promise, new Promise((_, reject) => setTimeout(() => reject(new Error(`${what} timed out`)), ms))])
}

async function loadFromSources() {
  let lastError = null
  for (const source of SOURCES) {
    const base = new URL(source.endsWith('/') ? source : `${source}/`, self.location.origin).href
    try {
      const mod = await withTimeout(import(/* @vite-ignore */ `${base}pyodide.mjs`), SOURCE_TIMEOUT_MS, base)
      const pyodide = await withTimeout(mod.loadPyodide({ indexURL: base }), SOURCE_TIMEOUT_MS * 3, base)
      return pyodide
    } catch (err) {
      lastError = err
    }
  }
  throw lastError || new Error('No Python source configured')
}

const ready = loadFromSources().then(async (pyodide) => {
  await pyodide.runPythonAsync(HARNESS)
  return pyodide
})

ready.then(
  () => self.postMessage({ type: 'ready' }),
  (err) => self.postMessage({ type: 'unavailable', message: String(err?.message || err) }),
)

self.onmessage = async (event) => {
  const { id, code, tests } = event.data
  try {
    const pyodide = await ready
    const run = pyodide.globals.get('_capi_run')
    try {
      const json = run(code, JSON.stringify(tests || []))
      self.postMessage({ id, type: 'result', result: JSON.parse(json) })
    } finally {
      run.destroy()
    }
  } catch (err) {
    self.postMessage({ id, type: 'failed', message: String(err?.message || err) })
  }
}
