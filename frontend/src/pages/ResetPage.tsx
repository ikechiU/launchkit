import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router'
import { resetPassword } from '@/auth/session'
import { FormField } from '@/components/FormField'
import { Button } from '@/components/ui/button'
import { useAction } from '@/lib/useAction'
import { useLinkToken } from '@/lib/useLinkToken'
import { AuthLayout } from './AuthLayout'

/** Where the link in the password email leads. */
export function ResetPage() {
  const navigate = useNavigate()
  const [token, forget] = useLinkToken('reset')
  const [password, setPassword] = useState('')
  const { busy, problem, run } = useAction()

  async function submit(event: FormEvent) {
    event.preventDefault()
    if (!(await run(() => resetPassword(token || 'none', password)))) return
    forget()
    void navigate('/app', { replace: true })
  }

  return (
    <AuthLayout title="Choose a new password" subtitle="You’ll be signed out everywhere else.">
      <title>Choose a new password | LaunchKit</title>
      <form noValidate onSubmit={(event) => void submit(event)} className="space-y-4">
        <FormField
          label="New password"
          type="password"
          autoComplete="new-password"
          hint="At least 10 characters."
          value={password}
          error={problem ?? undefined}
          onChange={(e) => setPassword(e.target.value)}
        />
        <Button type="submit" className="w-full" disabled={busy || password.length < 10}>
          Save and sign in
        </Button>
      </form>
      <p className="text-center text-sm text-muted-foreground">
        Link not working?{' '}
        <Link to="/forgot" className="font-medium text-brand underline-offset-4 hover:underline">
          Get a new one
        </Link>
      </p>
    </AuthLayout>
  )
}
