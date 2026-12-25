import { useState } from 'react'
import { LogOut } from 'lucide-react'
import { Link, Outlet, useNavigate, useParams } from 'react-router'
import { api, type Me } from '@/api'
import { logout } from '@/auth/session'
import { Logo } from '@/components/Logo'
import { ThemeToggle } from '@/components/ThemeToggle'
import { Button } from '@/components/ui/button'
import { Select } from '@/components/ui/select'
import { useLoad } from '@/lib/useLoad'
import { DemoBar } from './DemoBar'
import type { AppContext } from './workspaces'

export function AppShell({ me }: { me: Me }) {
  const navigate = useNavigate()
  const current = useParams().workspace
  const workspaces = useLoad(api.workspaces, String(me.id))
  const [signingOut, setSigningOut] = useState(false)

  async function signOut() {
    if (me.demo && !confirm('Leave this demo? You can’t come back to it, but you can start a new one.')) return
    setSigningOut(true)
    try {
      await logout()
    } finally {
      navigate('/login', { replace: true })
    }
  }

  return (
    <div className="flex min-h-dvh flex-col">
      {me.demo && <DemoBar me={me} />}
      <header className="border-b bg-card">
        <div className="mx-auto flex max-w-5xl flex-wrap items-center justify-between gap-x-4 gap-y-3 px-4 py-3 sm:px-6">
          <Logo to="/app" />
          {workspaces.data?.some((w) => w.id === current) && (
            <Select
              aria-label="Workspace"
              className="order-last w-full sm:order-none sm:w-64"
              value={current}
              onChange={(event) => navigate(event.target.value ? `/app/w/${event.target.value}` : '/app')}
            >
              {workspaces.data?.map((w) => (
                <option key={w.id} value={w.id}>
                  {w.name}
                </option>
              ))}
              <option value="">All workspaces, or a new one…</option>
            </Select>
          )}
          <div className="flex items-center gap-3">
            <Link to="/app/account" className="text-sm font-medium underline-offset-4 hover:underline">
              <span className="hidden md:inline">{me.fullName}</span>
              <span className="md:hidden">Account</span>
            </Link>
            <ThemeToggle />
            <Button variant="outline" size="sm" onClick={() => void signOut()} disabled={signingOut}>
              <LogOut aria-hidden="true" />
              {me.demo ? 'Leave demo' : 'Sign out'}
            </Button>
          </div>
        </div>
      </header>
      <main className="mx-auto w-full max-w-5xl flex-1 px-4 py-8 sm:px-6">
        <Outlet context={{ me, workspaces } satisfies AppContext} />
      </main>
    </div>
  )
}
