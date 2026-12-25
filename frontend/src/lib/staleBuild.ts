/**
 * After a deploy, a tab opened before it still asks for the old build's file names, which no longer
 * exist. Browsers word that failure differently; these cover Chrome, Firefox and Safari.
 */
const STALE_BUILD = [
  /Failed to fetch dynamically imported module/i,
  /error loading dynamically imported module/i,
  /Importing a module script failed/i,
  /Unable to preload CSS/i,
]

const KEY = 'launchkit:reloaded-for-new-build'
/** Don't reload again within this window, so a genuinely missing file can't cause a reload loop. */
const GUARD_MS = 30_000

export function isStaleBuildError(error: unknown): boolean {
  const message = error instanceof Error ? error.message : typeof error === 'string' ? error : ''
  return STALE_BUILD.some((pattern) => pattern.test(message))
}

/** Reloads once to fetch the new build. Returns false when it already tried recently. */
export function reloadForNewBuild(now = Date.now(), storage: Storage = sessionStorage, reload = () => location.reload()): boolean {
  const last = Number(storage.getItem(KEY) ?? 0)
  if (now - last < GUARD_MS) return false
  storage.setItem(KEY, String(now))
  reload()
  return true
}
