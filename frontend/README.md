# N.O.V.A. LearnAI frontend

React 19 + Vite 8 single-page app for N.O.V.A. LearnAI. See the root `README.md` for the full setup.

```bash
npm install
npm run dev      # http://localhost:5173, proxies /api to http://localhost:8080
npm run lint     # oxlint
npm run build    # production build in dist/
```

Environment:

- `VITE_API_PROXY_TARGET` (dev only): backend URL for the dev proxy (default `http://localhost:8080`).
- `VITE_API_BASE_URL` (build time): API origin when the built app is served from a different host than the API. Leave empty when the API is served on the same origin or through a proxy.

Structure:

```
src/
  lib/          api client, hash router, async hook, formatting
  context/      auth session (role-aware) and the student's joined courses
  components/   layout, UI primitives, charts, Markdown renderer, recommendations, attempt review
  pages/        landing (two portals), auth, student pages (my courses, course home, modules, module, quiz, result,
                marks, weak topics, study plan, assistant)
  pages/teacher teacher home, course, module (material + quizzes), quiz editor, roster, student detail
  styles/       design tokens and component styles (light and dark)
```
