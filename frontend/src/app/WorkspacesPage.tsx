import { Link, useNavigate } from 'react-router'
import { api, ROLE_LABELS } from '@/api'
import { NameForm } from '@/components/NameForm'
import { LoadError, LoadingBlock } from '@/components/PageState'
import { useApp } from './workspaces'

export function WorkspacesPage() {
  const { workspaces } = useApp()
  const navigate = useNavigate()

  async function create(name: string) {
    const made = await api.createWorkspace(name)
    workspaces.set([...(workspaces.data ?? []), made])
    navigate(`/app/w/${made.id}`)
  }

  return (
    <div className="space-y-8">
      <title>Your workspaces | LaunchKit</title>
      <header className="space-y-1">
        <h1 className="text-3xl font-semibold">Your workspaces</h1>
        <p className="text-muted-foreground">Each one has its own people and projects. Nobody outside it can see them.</p>
      </header>

      {workspaces.error ? <LoadError error={workspaces.error} onRetry={workspaces.reload} /> : !workspaces.data && <LoadingBlock rows={2} />}
      {workspaces.data && workspaces.data.length > 0 && (
        <ul className="grid gap-4 sm:grid-cols-2">
          {workspaces.data.map((w) => (
            <li key={w.id}>
              <Link to={`/app/w/${w.id}`} className="block rounded-xl border bg-card p-5 hover:border-brand">
                <span className="block font-heading text-lg font-semibold break-words">{w.name}</span>
                <span className="text-sm text-muted-foreground">{ROLE_LABELS[w.role]}</span>
              </Link>
            </li>
          ))}
        </ul>
      )}

      <section className="rounded-xl border bg-card p-5 sm:p-6">
        <h2 className="mb-4 text-lg font-semibold">{workspaces.data?.length === 0 ? 'Make your first workspace' : 'New workspace'}</h2>
        <NameForm label="Name" button="Create workspace" maxLength={80} placeholder="Your company or team" onSubmit={create} />
      </section>
    </div>
  )
}
