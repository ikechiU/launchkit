import { useEffect, useRef, useState } from 'react'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { Link, Navigate, useSearchParams } from 'react-router'
import { applyProblem } from '@/auth/applyProblem'
import { safeNext } from '@/auth/safeNext'
import { registerSchema, type RegisterForm } from '@/auth/schemas'
import { register as registerPerson } from '@/auth/session'
import { useSession } from '@/auth/useSession'
import { SessionLoading } from '@/components/SessionLoading'
import { FormField } from '@/components/FormField'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { AuthLayout } from './AuthLayout'
import { CheckEmail } from './CheckEmail'

export function RegisterPage() {
  const session = useSession()
  const [sentTo, setSentTo] = useState<string | null>(null)
  const [params] = useSearchParams()
  const next = safeNext(params.get('next'))
  // Time on the form, sent to the backend: submissions under 2 seconds are treated as bots.
  const openedAt = useRef<number | null>(null)
  useEffect(() => {
    openedAt.current = performance.now()
  }, [])
  const form = useForm<RegisterForm>({
    resolver: zodResolver(registerSchema),
    defaultValues: { email: '', website: '' },
  })
  const { errors, isSubmitting } = form.formState

  if (session.status === 'signedIn') {
    return <Navigate to={next} replace />
  }
  // Until the refresh cookie has been checked we don't know if this visitor is already signed in.
  if (session.status === 'loading') {
    return <SessionLoading />
  }

  if (sentTo) {
    return (
      <CheckEmail to={sentTo} onAgain={() => setSentTo(null)}>
        Open the link in it to choose your password and finish. It works for 24 hours.
      </CheckEmail>
    )
  }

  async function onSubmit(values: RegisterForm) {
    try {
      await registerPerson({
        email: values.email,
        website: values.website ?? '',
        formElapsedMs: Math.round(performance.now() - (openedAt.current ?? performance.now())),
      })
      setSentTo(values.email)
    } catch (error) {
      applyProblem(error, form.setError, ['email'])
    }
  }

  return (
    <AuthLayout title="Create an account" subtitle="Start with your email address. We’ll send you a link to finish.">
      <form noValidate onSubmit={(event) => void form.handleSubmit(onSubmit)(event)} className="space-y-4">
        <FormField label="Email" type="email" autoComplete="email" error={errors.email?.message} {...form.register('email')} />
        {/* Honeypot: off-screen and skipped by keyboard and screen readers, so only bots fill it. */}
        <div aria-hidden="true" className="absolute -left-[9999px] h-px w-px overflow-hidden">
          <label>
            Website
            <input type="text" tabIndex={-1} autoComplete="off" {...form.register('website')} />
          </label>
        </div>
        {errors.root && <Alert tone="error">{errors.root.message}</Alert>}
        <Button type="submit" className="w-full" disabled={isSubmitting}>
          {isSubmitting ? 'Sending…' : 'Email me a link'}
        </Button>
      </form>
      <p className="text-center text-sm text-muted-foreground">
        Already have an account?{' '}
        <Link to={{ pathname: '/login', search: params.toString() }} className="font-medium text-brand underline-offset-4 hover:underline">
          Sign in
        </Link>
      </p>
    </AuthLayout>
  )
}
