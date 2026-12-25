import { Navigate, useLocation } from 'react-router'
import { useSession } from '@/auth/useSession'
import { SessionLoading } from '@/components/SessionLoading'
import { AppShell } from './AppShell'

/** Gate for /app: waits for the session to restore, then shows the app or sends to sign-in. */
export function RequireAuth() {
  const session = useSession()
  const location = useLocation()

  if (session.status === 'loading') return <SessionLoading />
  if (!session.user) {
    return <Navigate to={`/login?next=${encodeURIComponent(location.pathname + location.search)}`} replace />
  }
  // A new key per person, so nothing of the last one stays on screen
  return <AppShell key={session.user.id} me={session.user} />
}
