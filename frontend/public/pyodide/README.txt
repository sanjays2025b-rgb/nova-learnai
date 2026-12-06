Pyodide 314.0.8 (https://pyodide.org): Python compiled to WebAssembly, used to run students' code for
coding exercises inside their own browser. Licensed under the Mozilla Public License 2.0
(https://www.mozilla.org/MPL/2.0/); source: https://github.com/pyodide/pyodide.

The app first loads Pyodide from the jsDelivr CDN (fast, cached) and falls back to this copy when the CDN
can't be reached. To change the order set VITE_PYODIDE_URLS, e.g. VITE_PYODIDE_URLS=/pyodide/ to use only this copy.
