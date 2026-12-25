import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { Logo } from '@/components/Logo'
import { ThemeToggle } from '@/components/ThemeToggle'

export function PrivacyPage() {
  return (
    <div className="mx-auto max-w-3xl px-4 pb-16 sm:px-6">
      <title>Privacy | LaunchKit</title>
      <header className="flex items-center justify-between gap-3 py-5">
        <Logo />
        <ThemeToggle />
      </header>
      <main className="space-y-8 py-8">
        <div className="space-y-3">
          <h1 className="text-4xl font-semibold">Privacy</h1>
          <p className="text-lg text-muted-foreground">
            LaunchKit is a portfolio project by Ikechi Ucheagwu, not a company. Please don’t put anything confidential in it.
          </p>
        </div>
        <Part title="What is kept">
          <li>Your name, your email address, and a scrambled form of your password that can’t be turned back.</li>
          <li>The workspaces and projects you make, who is in them, and a log of who did what.</li>
          <li>When you last used your account.</li>
          <li>The web server also logs requests with their internet address, to keep the site safe.</li>
        </Part>
        <Part title="What isn’t">
          <li>No tracking, no advertising, and nothing is sold or used to train AI.</li>
          <li>One cookie, which keeps you signed in. Your browser also remembers your choice of theme.</li>
          <li>No real payments. Stripe runs in test mode, so never enter a real card.</li>
        </Part>
        <Part title="Who else sees it">
          <li>People in your workspaces see your name, email address and role.</li>
          <li>Mailjet delivers the emails: sign-up, password and invite links, and a notice before an unused account is deleted.</li>
          <li>If you try a paid plan, Stripe gets the workspace’s name, your email address, and what you type on its payment page.</li>
        </Part>
        <Part title="When it is deleted">
          <li>At once, when you delete your account under Your account. Workspaces only you are in go with it.</li>
          <li>After 30 days without signing in. You get an email 7 days before.</li>
          <li>Demos are deleted after 48 hours.</li>
          <li>Workspaces other people still use stay with them. Their log no longer shows your name, but keeps the address you were invited with.</li>
        </Part>
        <p>
          Questions? Reach me through{' '}
          <a href="https://ikechi.dev" className="font-medium text-brand underline underline-offset-4">
            ikechi.dev
          </a>
          .{' '}
          <Link to="/" className="font-medium text-brand underline underline-offset-4">
            Back to LaunchKit
          </Link>
        </p>
      </main>
    </div>
  )
}

function Part({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section>
      <h2 className="text-xl font-semibold">{title}</h2>
      <ul className="mt-3 list-disc space-y-2 pl-5">{children}</ul>
    </section>
  )
}
