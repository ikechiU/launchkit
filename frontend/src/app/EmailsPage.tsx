import { api } from '@/api'
import { EmptyState, LoadError, LoadingBlock } from '@/components/PageState'
import { buttonVariants } from '@/components/ui/button-variants'
import { dateTime } from '@/lib/date'
import { useLoad } from '@/lib/useLoad'
import { atLeast, useWorkspace } from './workspaces'

export function EmailsPage() {
  const { workspace } = useWorkspace()
  if (!atLeast(workspace.role, 'ADMIN')) return <p className="text-muted-foreground">Only admins and owners can read the emails.</p>
  return <Inbox workspace={workspace.id} />
}

function Inbox({ workspace }: { workspace: string }) {
  const emails = useLoad(() => api.emails(workspace), workspace)
  if (emails.error) return <LoadError error={emails.error} onRetry={emails.reload} />
  if (!emails.data) return <LoadingBlock />
  return (
    <div className="space-y-4">
      <p className="text-sm text-muted-foreground">What LaunchKit would have emailed. Nothing here was sent to anyone.</p>
      {emails.data.length === 0 && <EmptyState title="No emails yet">Invite someone under People, and the email appears here.</EmptyState>}
      {emails.data.map((email) => (
        <article key={email.id} className="space-y-3 rounded-xl border bg-card p-5">
          <header>
            <h2 className="font-semibold break-words">{email.subject}</h2>
            <p className="text-sm break-all text-muted-foreground">
              To {email.recipient}, {dateTime(email.at)}
            </p>
          </header>
          <p className="break-words">{email.body}</p>
          <a href={email.link} target="_blank" rel="noreferrer" className={buttonVariants({ variant: 'outline', size: 'sm' })}>
            Open the invite
          </a>
        </article>
      ))}
    </div>
  )
}
