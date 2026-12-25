import { Moon, Sun } from 'lucide-react'
import { setTheme, useTheme } from '@/lib/theme'
import { buttonVariants } from './ui/button-variants'

export function ThemeToggle({ className }: { className?: string }) {
  const next = useTheme() === 'dark' ? 'light' : 'dark'
  const label = `Switch to ${next} theme`
  return (
    <button type="button" className={buttonVariants({ variant: 'outline', size: 'sm', className })} aria-label={label} title={label} onClick={() => setTheme(next)}>
      {next === 'dark' ? <Moon aria-hidden="true" /> : <Sun aria-hidden="true" />}
    </button>
  )
}
