import { useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { api, ROLE_LABELS, type Invite, type InvitedRole } from '@/api'
import { FormField } from '@/components/FormField'
import { LoadError, LoadingBlock } from '@/components/PageState'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Label } from '@/components/ui/label'
import { Select } from '@/components/ui/select'
import { date } from '@/lib/date'
import { useAction } from '@/lib/useAction'
import { useLoad } from '@/lib/useLoad'

/** Inviting people, and the invites nobody has accepted yet. */
export function Invites({ workspace, demo }: { workspace: string; demo: boolean }) {
  const invites = useLoad(() => api.invites(workspace), workspace)
  const [email, setEmail] = useState('')
  const [role, setRole] = useState<InvitedRole>('MEMBER')
  const [sentTo, setSentTo] = useState<string | null>(null)
  const form = useAction()
  const list = useAction()

  async function submit(event: FormEvent) {
    event.preventDefault()
    setSentTo(null)
    const to = email.trim()
    if (!(await form.run(() => api.invite(workspace, to, role)))) return
    setSentTo(to)
    setEmail('')
    invites.reload()
  }

  async function sendAgain(invite: Invite) {
    setSentTo(null)
    if (await list.run(() => api.resendInvite(workspace, invite.id))) setSentTo(invite.email)
    invites.reload()
  }

  async function cancel(invite: Invite) {
    if (!confirm(`Cancel the invite to ${invite.email}? Its link will stop working.`)) return
    setSentTo(null)
    await list.run(() => api.cancelInvite(workspace, invite.id))
    invites.reload()
  }

  return (
    <section className="space-y-4">
      <h2 className="text-lg font-semibold">Invite someone</h2>
      <form noValidate onSubmit={(event) => void submit(event)} className="flex flex-wrap items-start gap-3">
        <div className="min-w-0 flex-1 basis-60">
          <FormField label="Email" type="email" autoComplete="off" value={email} error={form.problem ?? undefined} onChange={(e) => setEmail(e.target.value)} />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="invite-role">Role</Label>
          <Select id="invite-role" className="w-32" value={role} onChange={(e) => setRole(e.target.value as InvitedRole)}>
            <option value="MEMBER">Member</option>
            <option value="ADMIN">Admin</option>
          </Select>
        </div>
        <Button type="submit" className="mt-6" disabled={form.busy || !email.trim()}>
          Send invite
        </Button>
      </form>
      {sentTo && (
        <Alert>
          {demo ? (
            <>
              The invite for {sentTo} is ready. This is a demo, so it isn’t really sent:{' '}
              <Link to="../emails" relative="path" className="font-medium underline underline-offset-4">
                read it under Emails
              </Link>
              .
            </>
          ) : (
            `The invite is on its way to ${sentTo}.`
          )}
        </Alert>
      )}
      {list.problem && <Alert tone="error">{list.problem}</Alert>}
      {invites.error ? (
        <LoadError error={invites.error} onRetry={invites.reload} />
      ) : !invites.data ? (
        <LoadingBlock rows={1} />
      ) : (
        invites.data.length > 0 && (
          <>
            <h3 className="font-medium">Waiting for an answer</h3>
            <ul className="divide-y rounded-xl border bg-card">
              {invites.data.map((invite) => (
                <li key={invite.id} className="flex flex-wrap items-center justify-between gap-3 px-5 py-4">
                  <div className="min-w-0">
                    <p className="font-medium break-all">{invite.email}</p>
                    <p className="text-sm text-muted-foreground">
                      {ROLE_LABELS[invite.role]}, {new Date(invite.expiresAt) > new Date() ? 'expires' : 'expired'} {date(invite.expiresAt)}
                    </p>
                  </div>
                  <div className="flex gap-2">
                    <Button size="sm" variant="outline" aria-label={`Send again to ${invite.email}`} disabled={list.busy} onClick={() => void sendAgain(invite)}>
                      Send again
                    </Button>
                    <Button size="sm" variant="outline" aria-label={`Cancel the invite to ${invite.email}`} disabled={list.busy} onClick={() => void cancel(invite)}>
                      Cancel
                    </Button>
                  </div>
                </li>
              ))}
            </ul>
          </>
        )
      )}
    </section>
  )
}
