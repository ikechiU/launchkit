import type { ReactNode } from 'react'
import { Logo } from '@/components/Logo'
import { ThemeToggle } from '@/components/ThemeToggle'

/** Centered card for sign-in and sign-up, with a short pitch beside it on wide screens. */
export function AuthLayout({ title, subtitle, children }: { title: string; subtitle: string; children: ReactNode }) {
  return (
    <div className="grid min-h-dvh lg:grid-cols-[1fr_1.1fr]">
      <aside className="hidden flex-col justify-between bg-panel p-10 text-panel-foreground lg:flex">
        <Logo className="text-panel-foreground" />
        <div className="space-y-4">
          <p className="font-heading text-3xl leading-tight">
            Your team, your customers, one place to start.
          </p>
          <p className="max-w-md text-panel-foreground/75">
            Workspaces, roles and data that stays apart: the groundwork every paid web app needs before its first feature.
          </p>
        </div>
        <p className="text-sm text-panel-foreground/60">A portfolio project by Ikechi Ucheagwu.</p>
      </aside>
      <main className="relative flex items-center justify-center px-4 py-10 sm:px-8">
        <ThemeToggle className="absolute top-4 right-4" />
        <div className="w-full max-w-md space-y-6">
          <Logo className="lg:hidden" />
          <header className="space-y-1">
            <h1 className="text-3xl font-semibold">{title}</h1>
            <p className="text-muted-foreground">{subtitle}</p>
          </header>
          {children}
        </div>
      </main>
    </div>
  )
}
