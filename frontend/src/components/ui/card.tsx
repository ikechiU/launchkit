import type { ComponentProps } from 'react'
import { clsx } from 'clsx'

export function Card({ className, ...props }: ComponentProps<'div'>) {
  return <div className={clsx('rounded-xl border bg-card text-card-foreground shadow-sm', className)} {...props} />
}
