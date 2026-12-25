import { useEffect } from 'react'
import { Link, useLocation } from 'react-router'
import { forgetSession } from '@/auth/session'
import { useSession } from '@/auth/useSession'
import { DemoButton } from '@/components/DemoButton'
import { Logo } from '@/components/Logo'
import { ThemeToggle } from '@/components/ThemeToggle'
import { Alert } from '@/components/ui/alert'
import { buttonVariants } from '@/components/ui/button-variants'

const POINTS = [
  ['Every company apart', 'Workspaces can’t see each other. The code checks, and the database checks again.'],
  ['Three clear roles', 'Members do the work, admins run the team, owners hold the keys. Removing someone works at once.'],
  ['A base to build on', 'Projects are only an example. Replace them with your product and keep the rest.'],
]

export function LandingPage() {
  const session = useSession()
  const signedIn = session.status === 'signedIn'
  // The id of the account that was just deleted, when coming from there
  const deleted = (useLocation().state as { deleted?: number } | null)?.deleted
  const isGone = deleted !== undefined && session.user?.id === deleted
  useEffect(() => {
    if (isGone) forgetSession()
  }, [isGone])
  return (
    <div className="mx-auto max-w-5xl px-4 pb-16 sm:px-6">
      <header className="flex items-center justify-between gap-3 py-5">
        <Logo />
        <div className="flex items-center gap-2">
          <ThemeToggle />
          <Link to={signedIn ? '/app' : '/login'} className={buttonVariants({ variant: 'outline', size: 'sm' })}>
            {signedIn ? 'Open the app' : 'Sign in'}
          </Link>
        </div>
      </header>
      <main>
        {deleted !== undefined && !signedIn && <Alert>Your account and data are deleted.</Alert>}
        <div className="max-w-2xl py-12 sm:py-20">
          <h1 className="text-4xl font-semibold sm:text-5xl">The part of your SaaS nobody sees, done properly</h1>
          <p className="mt-5 text-lg text-muted-foreground">Workspaces, teams and roles, ready for the product you actually want to build.</p>
          <div className="mt-8 flex flex-wrap items-start gap-3">
            {signedIn ? (
              <Link to="/app" className={buttonVariants({ size: 'lg' })}>
                Open the app
              </Link>
            ) : (
              <>
                <DemoButton />
                <Link to="/register" className={buttonVariants({ size: 'lg', variant: 'outline' })}>
                  Create an account
                </Link>
              </>
            )}
          </div>
          {!signedIn && <p className="mt-4 text-sm text-muted-foreground">The demo is yours alone, needs no sign-up, and is deleted after 48 hours.</p>}
        </div>
        <div className="grid gap-4 sm:grid-cols-3">
          {POINTS.map(([title, text]) => (
            <section key={title} className="rounded-xl border bg-card p-5">
              <h2 className="text-lg font-semibold">{title}</h2>
              <p className="mt-2 text-sm text-muted-foreground">{text}</p>
            </section>
          ))}
        </div>
      </main>
      <footer className="mt-12 text-sm text-muted-foreground">
        <Link to="/privacy" className="underline-offset-4 hover:underline">
          Privacy
        </Link>
      </footer>
    </div>
  )
}
