import { Link } from 'react-router'
import { buttonVariants } from '@/components/ui/button-variants'

export function NotFoundPage() {
  return (
    <main className="flex min-h-dvh flex-col items-center justify-center gap-4 px-4 text-center">
      <p className="font-mono text-sm text-muted-foreground">404</p>
      <h1 className="text-3xl font-semibold">This page doesn&rsquo;t exist</h1>
      <Link to="/" className={buttonVariants({ variant: 'outline' })}>
        Back to the start
      </Link>
    </main>
  )
}
