import { useNavigate } from 'react-router'
import { startDemo } from '@/auth/session'
import { useAction } from '@/lib/useAction'
import { Alert } from './ui/alert'
import { Button } from './ui/button'

/** One click to a private, filled-in demo. */
export function DemoButton({ className }: { className?: string }) {
  const navigate = useNavigate()
  const { busy, problem, run } = useAction()
  return (
    <div className="space-y-3">
      <Button
        size="lg"
        className={className}
        disabled={busy}
        onClick={() =>
          void run(async () => {
            await startDemo()
            void navigate('/app')
          })
        }
      >
        {busy ? 'Preparing your demo…' : 'Try the live demo'}
      </Button>
      {problem && <Alert tone="error">{problem}</Alert>}
    </div>
  )
}
