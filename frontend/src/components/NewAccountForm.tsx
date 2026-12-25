import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { Link } from 'react-router'
import { applyProblem } from '@/auth/applyProblem'
import { newAccountSchema, type NewAccountForm as Values } from '@/auth/schemas'
import { FormField } from './FormField'
import { Alert } from './ui/alert'
import { Button } from './ui/button'

/** Name and password, once the address is proven. */
export function NewAccountForm({ button, onSubmit }: { button: string; onSubmit: (values: Values) => Promise<void> }) {
  const form = useForm<Values>({ resolver: zodResolver(newAccountSchema), defaultValues: { fullName: '', password: '' } })
  const { errors, isSubmitting } = form.formState

  async function submit(values: Values) {
    try {
      await onSubmit(values)
    } catch (error) {
      applyProblem(error, form.setError, ['fullName', 'password'])
    }
  }

  return (
    <form noValidate onSubmit={(event) => void form.handleSubmit(submit)(event)} className="space-y-4">
      <FormField label="Full name" autoComplete="name" error={errors.fullName?.message} {...form.register('fullName')} />
      <FormField
        label="Password"
        type="password"
        autoComplete="new-password"
        hint="At least 10 characters."
        error={errors.password?.message}
        {...form.register('password')}
      />
      {errors.root && <Alert tone="error">{errors.root.message}</Alert>}
      <Button type="submit" className="w-full" disabled={isSubmitting}>
        {isSubmitting ? 'Creating account…' : button}
      </Button>
      <p className="text-sm text-muted-foreground">
        What is kept, and for how long, is on the{' '}
        <Link to="/privacy" className="font-medium text-brand underline underline-offset-4">
          privacy page
        </Link>
        .
      </p>
    </form>
  )
}
