import type { ComponentProps } from 'react'
import { cn } from '@/lib/utils'

const tones = {
  error: 'border-destructive/40 bg-destructive/5 text-destructive',
  warning: 'border-warning-foreground/20 bg-warning-bg text-warning-foreground',
  info: 'border-border bg-muted text-foreground',
} as const

export function Alert({ className, tone = 'info', ...props }: ComponentProps<'div'> & { tone?: keyof typeof tones }) {
  return (
    <div role={tone === 'error' ? 'alert' : 'status'} className={cn('rounded-md border px-4 py-3 text-sm', tones[tone], className)} {...props} />
  )
}
