import { Link } from 'react-router'
import { clsx } from 'clsx'

export function Logo({ className, to = '/' }: { className?: string; to?: string }) {
  return (
    <Link to={to} className={clsx('inline-flex items-center gap-2 font-heading text-xl font-semibold', className)}>
      <svg aria-hidden="true" viewBox="0 0 32 32" className="size-7">
        <rect width="32" height="32" rx="7" fill="#0f1a14" />
        <path d="M16 24V9M9.5 15.5 16 9l6.5 6.5" fill="none" stroke="#c8f169" strokeWidth="3.5" strokeLinecap="round" strokeLinejoin="round" />
      </svg>
      LaunchKit
    </Link>
  )
}
