import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router'
import { api, type Offer, type PlanUsage } from '@/api'
import { LoadError, LoadingBlock } from '@/components/PageState'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { date } from '@/lib/date'
import { goTo } from '@/lib/goTo'
import { useAction } from '@/lib/useAction'
import { useLoad } from '@/lib/useLoad'
import { cn } from '@/lib/utils'
import { useWorkspace } from './workspaces'

export function PlanPage() {
  const { workspace } = useWorkspace()
  const usage = useLoad(() => api.plan(workspace.id), workspace.id)
  const { busy, problem, run } = useAction()
  const [params, setParams] = useSearchParams()
  const [thanks, setThanks] = useState(false)
  const back = params.has('paid')
  const { reload } = usage

  // Back from Stripe's page. Its message to the server may still be on the way, so ask.
  useEffect(() => {
    if (!back) return
    void api
      .refreshPlan(workspace.id)
      .catch(() => undefined) // the message will do it
      .finally(() => {
        setThanks(true)
        setParams({}, { replace: true })
        reload()
      })
  }, [back, workspace.id, setParams, reload])

  if (usage.error) return <LoadError error={usage.error} onRetry={usage.reload} />
  if (!usage.data) return <LoadingBlock />
  const { data } = usage
  const current = data.offers.find((offer) => offer.plan === data.plan)!
  const people = data.members + data.invites
  const isOwner = workspace.role === 'OWNER'

  async function change(to: Offer) {
    setThanks(false)
    const question = whatHappens(data, current, to)
    if (question && !confirm(question)) return
    await run(async () => {
      const { url } = await api.changePlan(workspace.id, to.plan)
      if (url) goTo(url)
    })
    usage.reload()
  }

  async function openInvoices() {
    await run(async () => goTo((await api.invoices(workspace.id)).url))
  }

  return (
    <div className="space-y-6">
      <section className="space-y-4 rounded-xl border bg-card p-5 sm:p-6">
        <h2 className="text-lg font-semibold">What you use on {current.name}</h2>
        <Used label="People" note={data.invites > 0 ? `including ${data.invites} invited` : undefined} used={people} limit={current.people} />
        <Used label="Projects" used={data.projects} limit={current.projects} />
        {data.paid && (
          <p className="text-sm text-muted-foreground">
            {data.paid.ending ? `${current.name} ends on ${date(data.paid.renewsAt)}. After that, this workspace is on Free.` : `Renews on ${date(data.paid.renewsAt)}.`}
          </p>
        )}
        {data.paid && isOwner && (
          <Button variant="outline" size="sm" disabled={busy} onClick={() => void openInvoices()}>
            Invoices and card
          </Button>
        )}
      </section>
      {data.paid?.pastDue && (
        <Alert tone="warning">The last payment failed. {isOwner ? 'Update the card under Invoices and card' : 'An owner needs to update the card'}, or this workspace goes back to Free.</Alert>
      )}
      {thanks && !usage.loading && (
        <Alert>{data.paid ? `Thank you. This workspace is now on ${current.name}.` : 'Stripe is still confirming the payment. Reload this page in a minute.'}</Alert>
      )}
      {problem && <Alert tone="error">{problem}</Alert>}
      <ul className="grid gap-4 sm:grid-cols-3">
        {data.offers.map((offer) => {
          const isCurrent = offer.plan === data.plan
          return (
            <li key={offer.plan} className={cn('flex flex-col gap-4 rounded-xl border bg-card p-5', isCurrent && 'border-brand')}>
              <div>
                <h3 className="text-lg font-semibold">{offer.name}</h3>
                <p className="text-sm text-muted-foreground">
                  <span className="text-2xl font-semibold text-foreground">${offer.dollarsAMonth}</span> a month
                </p>
              </div>
              <p className="flex-1 text-sm">
                {offer.people ?? 'Unlimited'} people
                <br />
                {offer.projects ?? 'Unlimited'} projects
              </p>
              {isCurrent ? (
                data.paid?.ending && isOwner ? (
                  <Button disabled={busy} onClick={() => void change(offer)}>
                    Keep {offer.name}
                  </Button>
                ) : (
                  <p className="flex h-10 items-center text-sm font-medium text-brand">Your plan</p>
                )
              ) : (
                isOwner && data.canPay && !(offer.plan === 'FREE' && data.paid?.ending) && (
                  <Button variant="outline" disabled={busy} onClick={() => void change(offer)}>
                    Change to {offer.name}
                  </Button>
                )
              )}
            </li>
          )
        })}
      </ul>
      <p className="text-sm text-muted-foreground">
        {!isOwner
          ? 'Only an owner can change the plan.'
          : data.canPay
            ? 'This is a demo: pay with card 4242 4242 4242 4242, any future date and any code. No real money moves.'
            : 'Payments aren’t connected here, so the plan can’t change.'}
      </p>
    </div>
  )
}

/** What to confirm before the change, or null when Stripe's page or a click on Keep says enough. */
function whatHappens(usage: PlanUsage, from: Offer, to: Offer): string | null {
  const over = whatIsOver(usage, to)
  const limits = over ? `${over} Nothing is deleted, but you can't add more until you're under the limit. ` : ''
  if (to.plan === 'FREE') return `${limits}You keep ${from.name} until the paid month is over. Change to Free after that?`
  if (!usage.paid || to.plan === from.plan) return null
  if (to.dollarsAMonth > from.dollarsAMonth) return `Your card is charged the difference for the rest of this month now. Change to ${to.name}?`
  return `${limits}What is left of ${from.name} is taken off your next invoices. Change to ${to.name}?`
}

function whatIsOver(usage: PlanUsage, to: Offer): string | null {
  const people = usage.members + usage.invites
  const over = [
    to.people !== null && people > to.people && `${people} people, counting invites`,
    to.projects !== null && usage.projects > to.projects && `${usage.projects} projects`,
  ].filter(Boolean)
  if (over.length === 0) return null
  return `This workspace has ${over.join(' and ')}, more than ${to.name} allows.`
}

function Used({ label, note, used, limit }: { label: string; note?: string; used: number; limit: number | null }) {
  const full = limit !== null && used >= limit
  return (
    <div className="space-y-1.5">
      <p className="flex flex-wrap justify-between gap-x-4 text-sm">
        <span className="font-medium">
          {label}
          {note && <span className="font-normal text-muted-foreground"> ({note})</span>}
        </span>
        <span>
          {used} of {limit ?? 'unlimited'}
          {full && (used > limit ? ', over the limit' : ', full')}
        </span>
      </p>
      {limit !== null && (
        <div aria-hidden="true" className="h-2 overflow-hidden rounded-full bg-muted">
          <div className={cn('h-full rounded-full', full ? 'bg-destructive' : 'bg-brand')} style={{ width: `${Math.min(100, (used / limit) * 100)}%` }} />
        </div>
      )}
    </div>
  )
}
