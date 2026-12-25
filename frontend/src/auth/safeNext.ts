/** Where to go after sign-in. Only same-site paths are followed, so ?next= can't send users off-site. */
export function safeNext(next: string | null): string {
  return next && next.startsWith('/') && !next.startsWith('//') ? next : '/app'
}
