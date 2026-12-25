import { useState } from 'react'
import { useNavigate } from 'react-router'
import { api } from '@/api'
import { FormField } from '@/components/FormField'
import { NameForm } from '@/components/NameForm'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { useAction } from '@/lib/useAction'
import { atLeast, useWorkspace } from './workspaces'

export function SettingsPage() {
  const { workspace, workspaces } = useWorkspace()
  const navigate = useNavigate()
  const [typed, setTyped] = useState('')
  const { busy, problem, run } = useAction()

  async function remove() {
    if (await run(() => api.deleteWorkspace(workspace.id))) {
      navigate('/app')
      workspaces.reload()
    }
  }

  if (!atLeast(workspace.role, 'ADMIN')) {
    return <p className="text-muted-foreground">Only admins and owners can change this workspace’s settings.</p>
  }
  return (
    <div className="space-y-6">
      <section className="rounded-xl border bg-card p-5 sm:p-6">
        <NameForm
          key={workspace.name}
          label="Workspace name"
          button="Save"
          maxLength={80}
          initial={workspace.name}
          onSubmit={async (name) => {
            const renamed = await api.renameWorkspace(workspace.id, name)
            workspaces.set((workspaces.data ?? []).map((w) => (w.id === renamed.id ? renamed : w)))
          }}
        />
      </section>
      {workspace.role === 'OWNER' && (
        <section className="space-y-4 rounded-xl border border-destructive/40 bg-card p-5 sm:p-6">
          <h2 className="text-lg font-semibold">Delete this workspace</h2>
          <p className="text-sm text-muted-foreground">Its projects are deleted for everyone, at once, and a paid plan ends without a refund. This can’t be undone.</p>
          <FormField label={`Type “${workspace.name}” to confirm`} value={typed} autoComplete="off" onChange={(e) => setTyped(e.target.value)} />
          {problem && <Alert tone="error">{problem}</Alert>}
          <Button variant="outline" className="border-destructive text-destructive" disabled={busy || typed.trim() !== workspace.name} onClick={() => void remove()}>
            Delete workspace
          </Button>
        </section>
      )}
    </div>
  )
}
