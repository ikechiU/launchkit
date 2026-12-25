import { Link, useNavigate } from 'react-router'
import { confirmSignUp } from '@/auth/session'
import { NewAccountForm } from '@/components/NewAccountForm'
import { useLinkToken } from '@/lib/useLinkToken'
import { AuthLayout } from './AuthLayout'

/** Where the link in the sign-up email leads. */
export function ConfirmPage() {
  const navigate = useNavigate()
  const [token, forget] = useLinkToken('confirm')
  return (
    <AuthLayout title="Finish signing up" subtitle="Your address is confirmed. Choose a name and a password.">
      <title>Finish signing up | LaunchKit</title>
      <NewAccountForm
        button="Create account"
        onSubmit={async (values) => {
          await confirmSignUp({ token: token || 'none', ...values })
          forget()
          void navigate('/app', { replace: true })
        }}
      />
      <p className="text-center text-sm text-muted-foreground">
        Link not working?{' '}
        <Link to="/register" className="font-medium text-brand underline-offset-4 hover:underline">
          Get a new one
        </Link>
      </p>
    </AuthLayout>
  )
}
