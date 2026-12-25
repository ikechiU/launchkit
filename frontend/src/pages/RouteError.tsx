import { useEffect, useState } from 'react'
import { Link, useRouteError } from 'react-router'
import { Logo } from '@/components/Logo'
import { buttonVariants } from '@/components/ui/button-variants'
import { isStaleBuildError, reloadForNewBuild } from '@/lib/staleBuild'

/** Shown instead of a blank page when a route fails to load or render. In the main bundle on purpose. */
export function RouteError() {
  const error = useRouteError()
  const stale = isStaleBuildError(error)
  // Reload straight away for a new deploy; only show this page if that already happened.
  const [reloading] = useState(() => stale && reloadForNewBuild())

  useEffect(() => {
    if (stale) return
    console.error(error)
  }, [error, stale])

  if (reloading) return null
  return (
    <div className="flex min-h-svh flex-col items-center justify-center gap-6 px-4 text-center">
      <Logo />
      <div className="max-w-md space-y-2">
        <h1 className="text-2xl font-semibold">{stale ? 'LaunchKit was updated' : 'Something went wrong'}</h1>
        <p className="text-muted-foreground">
          {stale
            ? 'A new version came out while this page was open. Reload to continue.'
            : 'This page couldn’t be shown. Reload to try again, or go back to the start.'}
        </p>
      </div>
      <div className="flex gap-3">
        <button type="button" className={buttonVariants({ variant: 'brand' })} onClick={() => location.reload()}>
          Reload
        </button>
        <Link to="/" className={buttonVariants({ variant: 'outline' })}>
          Go to the start
        </Link>
      </div>
    </div>
  )
}
