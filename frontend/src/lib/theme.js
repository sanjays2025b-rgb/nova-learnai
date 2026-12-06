// Interface theme: 'hud' (futuristic command console, the default) or 'classic' (the original light/dark look).
import { useEffect, useState } from 'react'

const KEY = 'capilearn.theme'
export const THEMES = ['hud', 'classic']
const BAR_COLOR = { hud: '#030912', classic: '#0b1220' }

export function storedTheme() {
  try {
    const t = localStorage.getItem(KEY)
    return THEMES.includes(t) ? t : 'hud'
  } catch {
    return 'hud'
  }
}

export function applyTheme(theme) {
  document.documentElement.dataset.theme = theme
  document.querySelector('meta[name="theme-color"]')?.setAttribute('content', BAR_COLOR[theme])
  try {
    localStorage.setItem(KEY, theme)
  } catch {
    // Private browsing: the theme still applies for this visit.
  }
}

export function useTheme() {
  const [theme, setTheme] = useState(storedTheme)
  useEffect(() => applyTheme(theme), [theme])
  return [theme, setTheme]
}
