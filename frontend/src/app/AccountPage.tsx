import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router'
import { api } from '@/api'
import { forgotPassword } from '@/auth/session'
import { FormField } from '@/components/FormField'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { useAction } from '@/lib/useAction'
import { useApp } from './workspaces'

export function AccountPage() {
  const { me } = useApp()
  const navigate = useNavigate()
  const [password, setPassword] = useState('')
  const [sent, setSent] = useState(false)
  const link = useAction()
  const deletion = useAction()

  async function remove(event: FormEvent) {
    event.preventDefault()
    if (!confirm('Delete your account for good? This can’t be undone.')) return
    if (!(await deletion.run(() => api.deleteAccount(password)))) return
    // The landing page ends the session. Here, being signed out would send them to sign in.
    void navigate('/', { replace: true, state: { deleted: me.id } })
  }

  return (
    <div className="space-y-6">
      <title>Your account | LaunchKit</title>
      <header className="space-y-1">
        <h1 className="text-3xl font-semibold">Your account</h1>
        <p className="break-all text-muted-foreground">
          {me.fullName}, {me.email}
        </p>
      </header>
      {me.demo ? (
        <p>This person is made up for your demo. With a real account, you can change your password and delete everything here.</p>
      ) : (
        <>
          <section className="space-y-4 rounded-xl border bg-card p-5 sm:p-6">
            <h2 className="text-lg font-semibold">Password</h2>
            <p className="text-sm text-muted-foreground">We’ll email you a link to choose a new one.</p>
            {sent && <Alert>Check your email. The link works for an hour.</Alert>}
            {link.problem && <Alert tone="error">{link.problem}</Alert>}
            <Button variant="outline" disabled={link.busy || sent} onClick={() => void link.run(() => forgotPassword(me.email)).then(setSent)}>
              Email me a link
            </Button>
          </section>
          <section className="space-y-4 rounded-xl border border-destructive/40 bg-card p-5 sm:p-6">
            <h2 className="text-lg font-semibold">Delete my account and data</h2>
            <p className="text-sm text-muted-foreground">
              Your account goes at once, with every workspace only you are in and its paid plan. This can’t be undone. The{' '}
              <Link to="/privacy" className="font-medium underline underline-offset-4">
                privacy page
              </Link>{' '}
              says what happens to workspaces you share.
            </p>
            <form noValidate onSubmit={(event) => void remove(event)} className="space-y-4">
              <FormField
                label="Your password, to confirm"
                type="password"
                autoComplete="current-password"
                value={password}
                error={deletion.problem ?? undefined}
                onChange={(e) => setPassword(e.target.value)}
              />
              <Button type="submit" variant="outline" className="border-destructive text-destructive" disabled={deletion.busy || !password}>
                Delete my account
              </Button>
            </form>
          </section>
        </>
      )}
    </div>
  )
}
