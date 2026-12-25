import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { api, ROLE_LABELS } from '@/api'
import { joinDemo, logout, signUpInvited } from '@/auth/session'
import { useSession } from '@/auth/useSession'
import { NewAccountForm } from '@/components/NewAccountForm'
import { LoadError, LoadingBlock } from '@/components/PageState'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { buttonVariants } from '@/components/ui/button-variants'
import { ApiError } from '@/auth/session'
import { useAction } from '@/lib/useAction'
import { useLinkToken } from '@/lib/useLinkToken'
import { useLoad } from '@/lib/useLoad'
import { AuthLayout } from './AuthLayout'

/** Where an invite's link leads: /invite#token. */
export function InvitePage() {
  const [token, forget] = useLinkToken('invite')
  const navigate = useNavigate()
  const session = useSession()
  const { busy, problem, run } = useAction()
  const [isNew, setIsNew] = useState(false)
  const invite = useLoad(() => (token ? api.previewInvite(token) : Promise.reject(new ApiError(404, {}))), token)

  async function accept() {
    await run(async () => {
      const { workspace } = await api.acceptInvite(token)
      forget()
      void navigate(`/app/w/${workspace}`, { replace: true })
    })
  }

  async function joinAsGuest() {
    await joinDemo(token)
    forget()
    void navigate('/app', { replace: true })
  }

  if (invite.error) {
    const { error } = invite
    // Used, replaced, cancelled or expired: the server says which. Anything else can be tried again.
    if (error instanceof ApiError && (error.status === 404 || error.status === 410)) {
      return (
        <AuthLayout title="This invite can’t be used" subtitle={error.problem.detail ?? 'Open the link from your email again.'}>
          <Link to="/app" className={buttonVariants({ variant: 'outline' })}>
            Open LaunchKit
          </Link>
        </AuthLayout>
      )
    }
    return (
      <AuthLayout title="Your invite" subtitle="It couldn’t be loaded.">
        <LoadError error={error} onRetry={invite.reload} />
      </AuthLayout>
    )
  }
  if (!invite.data || session.status === 'loading') {
    return (
      <AuthLayout title="Your invite" subtitle="One moment…">
        <LoadingBlock rows={1} />
      </AuthLayout>
    )
  }

  const { workspace, email, role, invitedBy, demo } = invite.data
  const next = `?next=${encodeURIComponent('/invite')}`
  return (
    <AuthLayout title={`Join ${workspace}`} subtitle={`${invitedBy ?? 'Someone'} invited ${email} as ${role === 'ADMIN' ? 'an admin' : 'a member'}.`}>
      <title>{`Join ${workspace} | LaunchKit`}</title>
      {problem && <Alert tone="error">{problem}</Alert>}
      {demo ? (
        <>
          <p className="text-sm text-muted-foreground">This is a demo, so one click makes you the person who was invited. You can switch back at the top of the page.</p>
          <Button disabled={busy} onClick={() => void run(joinAsGuest)}>
            Join as {email}
          </Button>
        </>
      ) : !session.user ? (
        isNew ? (
          <NewAccountForm
            button="Create account"
            // Signed in after this, so the button to join is next
            onSubmit={(values) => signUpInvited({ token, ...values })}
          />
        ) : (
          <div className="flex flex-wrap gap-3">
            <Button onClick={() => setIsNew(true)}>I’m new here</Button>
            <Link to={`/login${next}`} className={buttonVariants({ variant: 'outline' })}>
              I have an account
            </Link>
          </div>
        )
      ) : session.user.email === email ? (
        <Button disabled={busy} onClick={() => void accept()}>
          Join as {ROLE_LABELS[role].toLowerCase()}
        </Button>
      ) : (
        <>
          <Alert tone="warning">You’re signed in as {session.user.email}, and this invite is for another address.</Alert>
          <Button variant="outline" disabled={busy} onClick={() => void run(logout)}>
            Sign out to use it
          </Button>
        </>
      )}
    </AuthLayout>
  )
}
