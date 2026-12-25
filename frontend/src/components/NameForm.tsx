import { useState, type FormEvent } from 'react'
import { useAction } from '@/lib/useAction'
import { Button } from './ui/button'
import { FormField } from './FormField'

type Props = {
  label: string
  button: string
  maxLength: number
  initial?: string
  placeholder?: string
  /** Rejects with an ApiError to show its message under the field. */
  onSubmit: (name: string) => Promise<unknown>
}

/** One name and a button: a new workspace, a new project, or a new name for either. */
export function NameForm({ label, button, maxLength, initial = '', placeholder, onSubmit }: Props) {
  const [name, setName] = useState(initial)
  const { busy, problem, run } = useAction()

  async function submit(event: FormEvent) {
    event.preventDefault()
    if (await run(() => onSubmit(name.trim()))) setName(initial && name.trim())
  }

  return (
    <form onSubmit={(event) => void submit(event)} className="flex flex-wrap items-start gap-3">
      <div className="min-w-0 flex-1 basis-60">
        <FormField label={label} value={name} maxLength={maxLength} placeholder={placeholder} error={problem ?? undefined} onChange={(e) => setName(e.target.value)} />
      </div>
      <Button type="submit" className="mt-6" disabled={busy || !name.trim() || name.trim() === initial}>
        {button}
      </Button>
    </form>
  )
}
