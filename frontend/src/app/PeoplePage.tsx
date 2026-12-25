import { useNavigate } from 'react-router'
import { api, ROLE_LABELS, type Member, type Role } from '@/api'
import { LoadError, LoadingBlock } from '@/components/PageState'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Select } from '@/components/ui/select'
import { date } from '@/lib/date'
import { useAction } from '@/lib/useAction'
import { useLoad } from '@/lib/useLoad'
import { Invites } from './Invites'
import { atLeast, useWorkspace } from './workspaces'

export function PeoplePage() {
  const { me, workspace, workspaces } = useWorkspace()
  const navigate = useNavigate()
  const members = useLoad(() => api.members(workspace.id), workspace.id)
  const { busy, problem, run } = useAction()
  const mine = workspace.role

  async function changeRole(member: Member, role: Role) {
    await run(() => api.changeRole(workspace.id, member.userId, role))
    members.reload()
    if (member.userId === me.id) workspaces.reload()
  }

  async function remove(member: Member) {
    const leaving = member.userId === me.id
    if (!confirm(leaving ? `Leave ${workspace.name}?` : `Remove ${member.fullName} from ${workspace.name}?`)) return
    if (!(await run(() => api.removeMember(workspace.id, member.userId)))) return
    if (leaving) {
      navigate('/app')
      workspaces.reload()
    } else members.reload()
  }

  if (members.error) return <LoadError error={members.error} onRetry={members.reload} />
  if (!members.data) return <LoadingBlock />
  return (
    <div className="space-y-6">
      {problem && <Alert tone="error">{problem}</Alert>}
      <ul className="divide-y rounded-xl border bg-card">
        {members.data.map((member) => {
          const self = member.userId === me.id
          const canManage = atLeast(mine, 'ADMIN') && (member.role !== 'OWNER' || mine === 'OWNER')
          return (
            <li key={member.userId} className="flex flex-wrap items-center justify-between gap-3 px-5 py-4">
              <div className="min-w-0">
                <p className="font-medium break-words">
                  {member.fullName}
                  {self && <span className="font-normal text-muted-foreground"> (you)</span>}
                </p>
                <p className="text-sm break-all text-muted-foreground">
                  {member.email}, joined {date(member.joinedAt)}
                </p>
              </div>
              <div className="flex items-center gap-2">
                {canManage ? (
                  <Select
                    aria-label={`Role of ${member.fullName}`}
                    className="h-8 w-28"
                    value={member.role}
                    disabled={busy}
                    onChange={(event) => void changeRole(member, event.target.value as Role)}
                  >
                    {(Object.keys(ROLE_LABELS) as Role[])
                      .filter((role) => role !== 'OWNER' || mine === 'OWNER')
                      .map((role) => (
                        <option key={role} value={role}>
                          {ROLE_LABELS[role]}
                        </option>
                      ))}
                  </Select>
                ) : (
                  <span className="text-sm text-muted-foreground">{ROLE_LABELS[member.role]}</span>
                )}
                {(self || canManage) && (
                  <Button size="sm" variant="outline" aria-label={self ? undefined : `Remove ${member.fullName}`} disabled={busy} onClick={() => void remove(member)}>
                    {self ? 'Leave' : 'Remove'}
                  </Button>
                )}
              </div>
            </li>
          )
        })}
      </ul>
      {atLeast(mine, 'ADMIN') && <Invites workspace={workspace.id} demo={me.demo} />}
      <dl className="grid gap-3 text-sm sm:grid-cols-3">
        <Explained role="Member">Works on projects.</Explained>
        <Explained role="Admin">Also manages people and the workspace name.</Explained>
        <Explained role="Owner">Also manages owners and can delete the workspace.</Explained>
      </dl>
    </div>
  )
}

function Explained({ role, children }: { role: string; children: string }) {
  return (
    <div>
      <dt className="font-medium">{role}</dt>
      <dd className="text-muted-foreground">{children}</dd>
    </div>
  )
}
