import { useCallback, useEffect, useRef, useState } from 'react'

export type Load<T> = {
  data: T | undefined
  error: unknown
  /** True until the request for the current key has answered. Earlier data stays on screen meanwhile. */
  loading: boolean
  /** Fetches again, keeping the current data on screen until the new data arrives. */
  reload: () => void
  /** Replaces the data with a value already in hand, e.g. the response of a mutation. */
  set: (value: T) => void
}

type Result<T> = { request: string; data: T | undefined; error: unknown }

/**
 * Loads data for a screen. Re-runs whenever `key` changes (pass the user id and route params, so a
 * role switch or a new id refetches). Responses that arrive after a newer request are dropped.
 */
export function useLoad<T>(load: () => Promise<T>, key: string): Load<T> {
  const [nonce, setNonce] = useState(0)
  const [result, setResult] = useState<Result<T>>({ request: '', data: undefined, error: null })
  const loadRef = useRef(load)
  const request = `${key}#${nonce}`

  useEffect(() => {
    loadRef.current = load
  })

  useEffect(() => {
    let current = true
    loadRef.current().then(
      (data) => current && setResult({ request, data, error: null }),
      (error: unknown) => current && setResult((r) => ({ request, data: r.data, error })),
    )
    return () => {
      current = false
    }
  }, [request])

  const reload = useCallback(() => setNonce((n) => n + 1), [])
  const set = useCallback((data: T) => setResult((r) => ({ ...r, data, error: null })), [])
  return { data: result.data, error: result.error, loading: result.request !== request, reload, set }
}
