import { NavLink, Outlet, useParams } from 'react-router'
import { ROLE_LABELS } from '@/api'
import { ApiError } from '@/auth/session'
import { LoadError, LoadingBlock } from '@/components/PageState'
import { cn } from '@/lib/utils'
import { atLeast, useApp, type WorkspaceContext } from './workspaces'

const TABS = [
  { to: '', label: 'Projects', end: true },
  { to: 'people', label: 'People' },
  { to: 'activity', label: 'Activity', admin: true },
  { to: 'emails', label: 'Emails', admin: true, demo: true },
  { to: 'plan', label: 'Plan' },
  { to: 'settings', label: 'Settings' },
]

/** One workspace. Its pages get the workspace and the person's role in it. */
export function WorkspaceLayout() {
  const app = useApp()
  const id = useParams().workspace
  const { data, error, reload } = app.workspaces
  const workspace = data?.find((w) => w.id === id)

  if (!workspace) {
    if (error) return <LoadError error={error} onRetry={reload} />
    return data ? <LoadError error={new ApiError(404, {})} /> : <LoadingBlock />
  }
  return (
    // A new key per workspace, so the last one's data is never shown under this one's name
    <div key={workspace.id} className="space-y-6">
      <title>{`${workspace.name} | LaunchKit`}</title>
      <header>
        <h1 className="text-3xl font-semibold break-words">{workspace.name}</h1>
        <p className="mt-1 text-sm text-muted-foreground">Your role: {ROLE_LABELS[workspace.role]}</p>
      </header>
      <nav aria-label="Workspace" className="flex gap-1 overflow-x-auto overflow-y-hidden border-b">
        {TABS.filter((tab) => (!tab.admin || atLeast(workspace.role, 'ADMIN')) && (!tab.demo || app.me.demo)).map((tab) => (
          <NavLink
            key={tab.to}
            to={tab.to}
            end={tab.end}
            className={({ isActive }) =>
              cn('border-b-2 px-3 py-2 text-sm', isActive ? 'border-brand font-medium' : 'border-transparent text-muted-foreground hover:text-foreground')
            }
          >
            {tab.label}
          </NavLink>
        ))}
      </nav>
      <Outlet context={{ ...app, workspace } satisfies WorkspaceContext} />
    </div>
  )
}
