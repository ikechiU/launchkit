import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router'
import { applyProblem } from '@/auth/applyProblem'
import { safeNext } from '@/auth/safeNext'
import { loginSchema, type LoginForm } from '@/auth/schemas'
import { login } from '@/auth/session'
import { useSession } from '@/auth/useSession'
import { SessionLoading } from '@/components/SessionLoading'
import { DemoButton } from '@/components/DemoButton'
import { FormField } from '@/components/FormField'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { AuthLayout } from './AuthLayout'

export function LoginPage() {
  const session = useSession()
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const next = safeNext(params.get('next'))
  const form = useForm<LoginForm>({ resolver: zodResolver(loginSchema), defaultValues: { email: '', password: '' } })
  const { errors, isSubmitting } = form.formState

  if (session.status === 'signedIn') {
    return <Navigate to={next} replace />
  }
  // Until the refresh cookie has been checked we don't know if this visitor is signed in.
  if (session.status === 'loading') {
    return <SessionLoading />
  }

  async function onSubmit(values: LoginForm) {
    try {
      await login(values)
      navigate(next, { replace: true })
    } catch (error) {
      applyProblem(error, form.setError, ['email', 'password'])
    }
  }

  return (
    <AuthLayout title="Sign in" subtitle="Welcome back.">
      <form noValidate onSubmit={(event) => void form.handleSubmit(onSubmit)(event)} className="space-y-4">
        <FormField label="Email" type="email" autoComplete="email" error={errors.email?.message} {...form.register('email')} />
        <FormField
          label="Password"
          type="password"
          autoComplete="current-password"
          error={errors.password?.message}
          {...form.register('password')}
        />
        <p className="text-right text-sm">
          <Link to="/forgot" className="text-brand underline-offset-4 hover:underline">
            Forgot your password?
          </Link>
        </p>
        {errors.root && <Alert tone="error">{errors.root.message}</Alert>}
        <Button type="submit" className="w-full" disabled={isSubmitting}>
          {isSubmitting ? 'Signing in…' : 'Sign in'}
        </Button>
      </form>

      {!params.has('next') && <DemoButton className="w-full" />}

      <p className="text-center text-sm text-muted-foreground">
        New here?{' '}
        <Link to={{ pathname: '/register', search: params.toString() }} className="font-medium text-brand underline-offset-4 hover:underline">
          Create an account
        </Link>
      </p>
    </AuthLayout>
  )
}
