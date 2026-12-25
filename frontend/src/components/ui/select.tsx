import type { ComponentProps } from 'react'
import { cn } from '@/lib/utils'

/** A styled native select: keyboard and screen-reader behaviour for free, good on mobile. */
export function Select({ className, ...props }: ComponentProps<'select'>) {
  return (
    <select
      className={cn(
        'flex h-10 w-full rounded-md border border-input bg-card px-3 text-sm disabled:opacity-60 aria-invalid:border-destructive',
        className,
      )}
      {...props}
    />
  )
}
