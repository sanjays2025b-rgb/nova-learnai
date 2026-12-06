import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './styles/app.css'
import './styles/hud.css'
import App from './App.jsx'
import { applyTheme, storedTheme } from './lib/theme'

// Before the first render, so the page never flashes in the wrong theme.
applyTheme(storedTheme())

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <App />
  </StrictMode>,
)
