import type { AuthResponse, Me, Problem } from '@/api'

/**
 * Browser session, framework-agnostic.
 *
 * - The access token lives in memory only (never localStorage). A page load starts signed out
 *   and asks /auth/refresh, which uses the HttpOnly refresh cookie.
 * - Refreshes are single-flight within a tab and serialized across tabs with the Web Locks API:
 *   the refresh cookie rotates on every use, so two tabs refreshing at once would look like token
 *   reuse to the backend and revoke the session. With the lock, the second tab sends the new cookie.
 * - Tabs share sign-in and sign-out over a BroadcastChannel.
 */

export type SessionStatus = 'loading' | 'signedOut' | 'signedIn'

export type SessionState = {
  status: SessionStatus
  user: Me | null
  /** When the state last changed (ms), so a tab can tell another tab refreshed while it waited. */
  updatedAt: number
}

const LOCK_NAME = 'launchkit-auth-refresh'
const CHANNEL_NAME = 'launchkit-auth'
/** Refresh this long before the access token expires. */
const REFRESH_MARGIN_MS = 60_000

type Message = { type: 'session'; accessToken: string; expiresIn: number; user: Me } | { type: 'signedOut' }

let state: SessionState = { status: 'loading', user: null, updatedAt: 0 }
let accessToken: string | null = null
let refreshTimer: ReturnType<typeof setTimeout> | undefined
let inflight: Promise<boolean> | null = null
const listeners = new Set<() => void>()
const channel: BroadcastChannel | null = typeof BroadcastChannel === 'undefined' ? null : new BroadcastChannel(CHANNEL_NAME)

channel?.addEventListener('message', (event: MessageEvent<Message>) => {
  const message = event.data
  if (message.type === 'session') {
    adopt(message.accessToken, message.expiresIn, message.user)
  } else if (message.type === 'signedOut') {
    clear()
  }
})

// ---- store (for useSyncExternalStore) ---------------------------------------------------------

export function getSession(): SessionState {
  return state
}

export function subscribe(listener: () => void): () => void {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

function setState(next: Omit<SessionState, 'updatedAt'>) {
  state = { ...next, updatedAt: Date.now() }
  listeners.forEach((l) => l())
}

function adopt(token: string, expiresIn: number, user: Me) {
  accessToken = token
  clearTimeout(refreshTimer)
  const delay = Math.max(expiresIn * 1000 - REFRESH_MARGIN_MS, 5_000)
  refreshTimer = setTimeout(() => void refresh(), delay)
  setState({ status: 'signedIn', user })
}

function clear() {
  accessToken = null
  clearTimeout(refreshTimer)
  setState({ status: 'signedOut', user: null })
}

/** Stores a successful sign-in or refresh and tells the other tabs. */
export function applyAuthResponse(response: AuthResponse) {
  adopt(response.accessToken, response.expiresIn, response.user)
  channel?.postMessage({ type: 'session', accessToken: response.accessToken, expiresIn: response.expiresIn, user: response.user } satisfies Message)
}

// ---- requests ----------------------------------------------------------------------------------

export class ApiError extends Error {
  readonly status: number
  readonly problem: Problem

  constructor(status: number, problem: Problem) {
    super(problem.detail ?? problem.title ?? `Request failed (${status})`)
    this.status = status
    this.problem = problem
  }
}

export async function readProblem(response: Response): Promise<Problem> {
  try {
    return (await response.json()) as Problem
  } catch {
    return { status: response.status }
  }
}

/** POST JSON to a public auth endpoint and return the parsed body, or throw ApiError. */
async function postJson<T>(path: string, body?: unknown): Promise<T> {
  const response = await fetch(path, {
    method: 'POST',
    credentials: 'same-origin',
    headers: body === undefined ? undefined : { 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  if (!response.ok) {
    throw new ApiError(response.status, await readProblem(response))
  }
  return (response.status === 204 ? undefined : await response.json()) as T
}

/**
 * Exchanges the refresh cookie for a new access token. Resolves to true when signed in afterwards.
 * Concurrent callers in this tab share one request; other tabs wait on the same Web Lock.
 */
export function refresh(): Promise<boolean> {
  if (!inflight) {
    const requestedAt = Date.now()
    inflight = withLock(() => doRefresh(requestedAt)).finally(() => {
      inflight = null
    })
  }
  return inflight
}

async function doRefresh(requestedAt: number): Promise<boolean> {
  // Another tab refreshed while we waited for the lock, and broadcast its token: use that.
  if (state.status === 'signedIn' && state.updatedAt > requestedAt) {
    return true
  }
  try {
    applyAuthResponse(await postJson<AuthResponse>('/api/v1/auth/refresh'))
    return true
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) {
      clear()
      return false
    }
    throw error
  }
}

function withLock<T>(task: () => Promise<T>): Promise<T> {
  const locks = typeof navigator === 'undefined' ? undefined : navigator.locks
  return locks ? locks.request(LOCK_NAME, task) : task()
}

/**
 * fetch for protected API calls: adds the bearer token, and on a 401 refreshes once and retries.
 */
export async function authFetch(input: RequestInfo | URL, init?: RequestInit): Promise<Response> {
  // Resolve relative paths against the page, as a browser would (Node's Request cannot on its own).
  const url = typeof input === 'string' && typeof location !== 'undefined' ? new URL(input, location.href) : input
  const request = new Request(url, init)
  const retry = request.clone()
  const response = await fetch(withBearer(request))
  if (response.status !== 401) {
    return response
  }
  if (!(await refresh())) {
    return response
  }
  return fetch(withBearer(retry))
}

function withBearer(request: Request): Request {
  if (!accessToken) {
    return request
  }
  const headers = new Headers(request.headers)
  headers.set('Authorization', `Bearer ${accessToken}`)
  return new Request(request, { headers })
}

// ---- sign-in actions ---------------------------------------------------------------------------

export async function login(body: { email: string; password: string }): Promise<Me> {
  const response = await postJson<AuthResponse>('/api/v1/auth/login', body)
  applyAuthResponse(response)
  return response.user
}

/** Asks for the email with the link to sign up. */
export function register(body: { email: string; website: string; formElapsedMs: number }): Promise<void> {
  return postJson('/api/v1/auth/register', body)
}

type NewAccount = { token: string; fullName: string; password: string }

/** Finishes a sign-up with the token from the email, and signs in. */
export async function confirmSignUp(body: NewAccount): Promise<void> {
  applyAuthResponse(await postJson<AuthResponse>('/api/v1/auth/confirm', body))
}

/** Signs up with the token of an invite, which proves the address as well as a confirmation would. */
export async function signUpInvited(body: NewAccount): Promise<void> {
  applyAuthResponse(await postJson<AuthResponse>('/api/v1/auth/invited', body))
}

export function forgotPassword(email: string): Promise<void> {
  return postJson('/api/v1/auth/forgot', { email })
}

export async function resetPassword(token: string, password: string): Promise<void> {
  applyAuthResponse(await postJson<AuthResponse>('/api/v1/auth/reset', { token, password }))
}

/** Accepts an invite inside a demo by becoming the person it was written to. */
export function joinDemo(token: string): Promise<void> {
  return withLock(async () => applyAuthResponse(await postJson<AuthResponse>('/api/v1/auth/demo/join', { token })))
}

/** Makes a private demo and signs in as its owner. */
export async function startDemo(): Promise<void> {
  applyAuthResponse(await postJson<AuthResponse>('/api/v1/auth/demo'))
}

/** Becomes someone else in the same demo. Uses up the refresh cookie, so it takes its turn with refreshes. */
export function becomeDemoPerson(id: number): Promise<void> {
  return withLock(async () => applyAuthResponse(await postJson<AuthResponse>(`/api/v1/auth/demo/people/${id}`)))
}

export async function logout(): Promise<void> {
  try {
    await postJson<void>('/api/v1/auth/logout')
  } finally {
    forgetSession()
  }
}

/** Signed out in every tab, when the server has already ended the session. */
export function forgetSession() {
  clear()
  channel?.postMessage({ type: 'signedOut' } satisfies Message)
}

/** Called once on page load: resumes the session from the refresh cookie, if there is one. */
export async function restoreSession(): Promise<void> {
  try {
    await refresh()
  } catch {
    clear()
  }
}

/** Test-only: reset module state between tests. */
export function __resetForTests(status: SessionStatus = 'loading') {
  accessToken = null
  inflight = null
  clearTimeout(refreshTimer)
  state = { status, user: null, updatedAt: 0 }
}
