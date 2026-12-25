import { useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { forgotPassword } from '@/auth/session'
import { FormField } from '@/components/FormField'
import { Button } from '@/components/ui/button'
import { useAction } from '@/lib/useAction'
import { AuthLayout } from './AuthLayout'
import { CheckEmail } from './CheckEmail'

export function ForgotPage() {
  const [email, setEmail] = useState('')
  const [sentTo, setSentTo] = useState<string | null>(null)
  const { busy, problem, run } = useAction()

  async function submit(event: FormEvent) {
    event.preventDefault()
    const to = email.trim()
    if (await run(() => forgotPassword(to))) setSentTo(to)
  }

  if (sentTo) {
    return (
      <CheckEmail to={sentTo} onAgain={() => setSentTo(null)}>
        If it has an account, a link to choose a new password is on its way. It works for an hour.
      </CheckEmail>
    )
  }
  return (
    <AuthLayout title="Choose a new password" subtitle="We’ll email you a link.">
      <title>Choose a new password | LaunchKit</title>
      <form noValidate onSubmit={(event) => void submit(event)} className="space-y-4">
        <FormField label="Email" type="email" autoComplete="email" value={email} error={problem ?? undefined} onChange={(e) => setEmail(e.target.value)} />
        <Button type="submit" className="w-full" disabled={busy || !email.trim()}>
          Email me a link
        </Button>
      </form>
      <p className="text-center text-sm">
        <Link to="/login" className="font-medium text-brand underline-offset-4 hover:underline">
          Back to sign in
        </Link>
      </p>
    </AuthLayout>
  )
}
