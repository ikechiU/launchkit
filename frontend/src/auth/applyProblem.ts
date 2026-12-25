import type { FieldValues, Path, UseFormSetError } from 'react-hook-form'
import { ApiError } from './session'

/** Puts a server problem on the form: field errors on their fields, anything else on `root`. */
export function applyProblem<T extends FieldValues>(error: unknown, setError: UseFormSetError<T>, fields: readonly Path<T>[]) {
  if (error instanceof ApiError) {
    const fieldErrors = Object.entries(error.problem.errors ?? {}).filter(([field]) => fields.includes(field as Path<T>))
    fieldErrors.forEach(([field, message]) => setError(field as Path<T>, { message }))
    if (fieldErrors.length === 0) {
      const message = error.status === 429 ? 'Too many attempts. Wait a little and try again.' : error.message
      setError('root', { message })
    }
    return
  }
  setError('root', { message: 'Something went wrong. Check your connection and try again.' })
}
