import { useSyncExternalStore } from 'react'

export type Theme = 'light' | 'dark'

/** Also read by public/theme.js, which applies the theme before the first paint. */
export const THEME_KEY = 'launchkit.theme'

/** Used when storage is blocked, so the switch still works until the page is closed. */
let unsaved: Theme | null = null

const listeners = new Set<() => void>()

const device = () => window.matchMedia?.('(prefers-color-scheme: dark)')

function deviceTheme(): Theme {
  return device()?.matches ? 'dark' : 'light'
}

/** The theme picked by the visitor, or the device's when they haven't picked one. */
export function currentTheme(): Theme {
  let saved: string | null = unsaved
  try {
    saved = localStorage.getItem(THEME_KEY) ?? unsaved
  } catch {
    // Storage is blocked.
  }
  return saved === 'dark' || saved === 'light' ? saved : deviceTheme()
}

function apply() {
  document.documentElement.classList.toggle('dark', currentTheme() === 'dark')
  listeners.forEach((l) => l())
}

/** Going back to the device's own theme forgets the choice, so the site follows the device again. */
export function setTheme(theme: Theme) {
  const choice = theme === deviceTheme() ? null : theme
  unsaved = choice
  try {
    if (choice) localStorage.setItem(THEME_KEY, choice)
    else localStorage.removeItem(THEME_KEY)
  } catch {
    // Storage is blocked: `unsaved` keeps the choice for this page.
  }
  apply()
}

/** Follows the device, and a switch made in another tab. Call once at startup. */
export function watchTheme() {
  apply()
  device()?.addEventListener('change', apply)
  window.addEventListener('storage', (e) => {
    if (e.key === THEME_KEY || e.key === null) apply()
  })
}

export function useTheme(): Theme {
  return useSyncExternalStore((l) => {
    listeners.add(l)
    return () => listeners.delete(l)
  }, currentTheme)
}
