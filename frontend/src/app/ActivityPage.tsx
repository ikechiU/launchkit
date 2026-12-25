import { useState } from 'react'
import { api, ROLE_LABELS, type Activity } from '@/api'
import { LoadError, LoadingBlock } from '@/components/PageState'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { dateTime } from '@/lib/date'
import { useAction } from '@/lib/useAction'
import { useLoad } from '@/lib/useLoad'
import { atLeast, useWorkspace } from './workspaces'

const PAGE = 50

function sentence({ action, person, subject, role }: Activity): string {
  const who = person ?? 'someone who has left LaunchKit'
  const as = role ? ` as ${ROLE_LABELS[role].toLowerCase()}` : ''
  switch (action) {
    case 'WORKSPACE_CREATED':
      return `created the workspace “${subject}”`
    case 'WORKSPACE_RENAMED':
      return `renamed the workspace to “${subject}”`
    case 'PROJECT_ADDED':
      return `added the project “${subject}”`
    case 'PROJECT_RENAMED':
      return `renamed a project to “${subject}”`
    case 'PROJECT_DELETED':
      return `deleted the project “${subject}”`
    case 'INVITE_SENT':
      return `invited ${subject}${as}`
    case 'INVITE_RESENT':
      return `invited ${subject} again`
    case 'INVITE_CANCELLED':
      return `cancelled the invite to ${subject}`
    case 'MEMBER_JOINED':
      return `joined${as}`
    case 'ROLE_CHANGED':
      return `changed the role of ${who} to ${role ? ROLE_LABELS[role].toLowerCase() : 'another one'}`
    case 'MEMBER_REMOVED':
      return `removed ${who}`
    case 'MEMBER_LEFT':
      return 'left'
    case 'PLAN_CHANGED':
      return `changed the plan to ${subject}`
    case 'PLAN_CANCELLED':
      return `cancelled ${subject}, which lasts until the end of the paid month`
    case 'PLAN_KEPT':
      return `kept ${subject} after all`
  }
}

export function ActivityPage() {
  const { workspace } = useWorkspace()
  if (!atLeast(workspace.role, 'ADMIN')) return <p className="text-muted-foreground">Only admins and owners can see the activity log.</p>
  return <Log workspace={workspace.id} />
}

function Log({ workspace }: { workspace: string }) {
  const newest = useLoad(() => api.activity(workspace), workspace)
  const [older, setOlder] = useState<Activity[]>([])
  const [ended, setEnded] = useState(false)
  const { busy, problem, run } = useAction()

  if (newest.error) return <LoadError error={newest.error} onRetry={newest.reload} />
  if (!newest.data) return <LoadingBlock />
  const entries = [...newest.data, ...older]

  async function showOlder() {
    await run(async () => {
      const more = await api.activity(workspace, entries.at(-1)?.id)
      setOlder([...older, ...more])
      setEnded(more.length < PAGE)
    })
  }

  return (
    <div className="space-y-4">
      <p className="text-sm text-muted-foreground">Who did what, newest first. Entries can’t be changed or removed.</p>
      <ol className="divide-y rounded-xl border bg-card">
        {entries.map((entry) => (
          <li key={entry.id} className="flex flex-wrap justify-between gap-x-6 gap-y-1 px-5 py-3">
            <p className="min-w-0 break-words">
              <span className="font-medium">{entry.actor ?? (entry.action.startsWith('PLAN_') ? 'Stripe' : 'Someone who has left LaunchKit')}</span> {sentence(entry)}
            </p>
            <time dateTime={entry.at} className="text-sm text-muted-foreground">
              {dateTime(entry.at)}
            </time>
          </li>
        ))}
      </ol>
      {problem && <Alert tone="error">{problem}</Alert>}
      {newest.data.length === PAGE && !ended && (
        <Button variant="outline" disabled={busy} onClick={() => void showOlder()}>
          Show older
        </Button>
      )}
    </div>
  )
}
