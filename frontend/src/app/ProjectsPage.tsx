import { useState } from 'react'
import { api, type Project } from '@/api'
import { NameForm } from '@/components/NameForm'
import { EmptyState, LoadError, LoadingBlock } from '@/components/PageState'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { date } from '@/lib/date'
import { useAction } from '@/lib/useAction'
import { useLoad } from '@/lib/useLoad'
import { useWorkspace } from './workspaces'

export function ProjectsPage() {
  const { workspace } = useWorkspace()
  const projects = useLoad(() => api.projects(workspace.id), workspace.id)
  const [renaming, setRenaming] = useState<string | null>(null)
  const { busy, problem, run } = useAction()

  async function remove(project: Project) {
    if (!confirm(`Delete “${project.name}”? This can't be undone.`)) return
    if (await run(() => api.deleteProject(workspace.id, project.id))) projects.reload()
  }

  return (
    <div className="space-y-6">
      <NameForm
        label="New project"
        button="Add project"
        maxLength={120}
        onSubmit={async (name) => {
          await api.createProject(workspace.id, name)
          projects.reload()
        }}
      />
      {problem && <Alert tone="error">{problem}</Alert>}
      {projects.error ? (
        <LoadError error={projects.error} onRetry={projects.reload} />
      ) : !projects.data ? (
        <LoadingBlock />
      ) : projects.data.length === 0 ? (
        <EmptyState title="No projects yet">Add the first one above. Everyone in this workspace will see it.</EmptyState>
      ) : (
        <ul className="divide-y rounded-xl border bg-card">
          {projects.data.map((project) => (
            <li key={project.id} className="px-5 py-4">
              {renaming === project.id ? (
                <NameForm
                  label="Project name"
                  button="Save"
                  maxLength={120}
                  initial={project.name}
                  onSubmit={async (name) => {
                    await api.renameProject(workspace.id, project.id, name)
                    setRenaming(null)
                    projects.reload()
                  }}
                />
              ) : (
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div className="min-w-0">
                    <p className="font-medium break-words">{project.name}</p>
                    <p className="text-sm text-muted-foreground">
                      Added {date(project.createdAt)}
                      {project.createdBy && ` by ${project.createdBy}`}
                    </p>
                  </div>
                  <div className="flex gap-2">
                    <Button size="sm" variant="outline" aria-label={`Rename ${project.name}`} onClick={() => setRenaming(project.id)}>
                      Rename
                    </Button>
                    <Button size="sm" variant="outline" aria-label={`Delete ${project.name}`} disabled={busy} onClick={() => void remove(project)}>
                      Delete
                    </Button>
                  </div>
                </div>
              )}
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
