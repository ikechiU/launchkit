import type { ReactNode } from 'react'
import { Button } from '@/components/ui/button'
import { AuthLayout } from './AuthLayout'

/** After asking for a link. It never says whether the address has an account. */
export function CheckEmail({ to, onAgain, children }: { to: string; onAgain: () => void; children: ReactNode }) {
  return (
    <AuthLayout title="Check your email" subtitle={`We wrote to ${to}.`}>
      <title>Check your email | LaunchKit</title>
      <p>{children}</p>
      <p className="text-sm text-muted-foreground">Nothing after a few minutes? Look in your spam folder, or check the address and try again.</p>
      <Button variant="outline" onClick={onAgain}>
        Try again
      </Button>
    </AuthLayout>
  )
}
