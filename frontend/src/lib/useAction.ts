import { useState } from 'react'
import { ApiError } from '@/auth/session'

/** Runs one change at a time, and keeps the message if it is refused. */
export function useAction() {
  const [busy, setBusy] = useState(false)
  const [problem, setProblem] = useState<string | null>(null)

  /** Resolves to true if the change went through. */
  async function run(change: () => Promise<unknown>): Promise<boolean> {
    setBusy(true)
    setProblem(null)
    try {
      await change()
      return true
    } catch (error) {
      setProblem(
        error instanceof ApiError
          ? (Object.values(error.problem.errors ?? {})[0] ?? error.message)
          : 'Something went wrong. Check your connection and try again.',
      )
      return false
    } finally {
      setBusy(false)
    }
  }

  return { busy, problem, run }
}
