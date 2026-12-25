/** Full-page placeholder while the session is restored from the refresh cookie on page load. */
export function SessionLoading() {
  return (
    <div className="flex min-h-dvh items-center justify-center" aria-busy="true">
      <p className="text-sm text-muted-foreground">Loading your session…</p>
    </div>
  )
}
