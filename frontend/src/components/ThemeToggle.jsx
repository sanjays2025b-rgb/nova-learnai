import { useTheme } from '../lib/theme'
import Icon from './Icon'

/** Switches between the HUD interface and the classic one; the choice is remembered on this device. */
export default function ThemeToggle({ className = '' }) {
  const [theme, setTheme] = useTheme()
  const next = theme === 'hud' ? 'classic' : 'hud'
  return (
    <button
      type="button"
      className={`theme-toggle ${className}`}
      onClick={() => setTheme(next)}
      title={next === 'classic' ? 'Switch to the classic look' : 'Switch to the HUD look'}
      aria-label={next === 'classic' ? 'Switch to the classic look' : 'Switch to the HUD look'}
    >
      <Icon name="layers" size={15} />
      <span>{theme === 'hud' ? 'HUD' : 'Classic'}</span>
    </button>
  )
}
