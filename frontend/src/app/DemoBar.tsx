import { api, ROLE_LABELS, type Me } from '@/api'
import { becomeDemoPerson } from '@/auth/session'
import { Select } from '@/components/ui/select'
import { dateTime } from '@/lib/date'
import { useAction } from '@/lib/useAction'
import { useLoad } from '@/lib/useLoad'

/** For visitors in a demo: look through someone else's eyes, and when it all goes. */
export function DemoBar({ me }: { me: Me }) {
  const demo = useLoad(api.demo, String(me.id))
  const { busy, problem, run } = useAction()
  if (!demo.data) return null
  return (
    <aside aria-label="Demo" className="bg-panel text-panel-foreground">
      <div className="mx-auto flex max-w-5xl flex-wrap items-center justify-between gap-x-6 gap-y-2 px-4 py-2 text-sm sm:px-6">
        <p>{problem ?? `Your private demo, with everything in it deleted after ${dateTime(demo.data.expiresAt)}`}</p>
        <label className="flex items-center gap-2">
          <span className="shrink-0">View as</span>
          <Select
            className="h-8 w-48 bg-card text-foreground"
            value={me.id}
            disabled={busy}
            onChange={(event) => void run(() => becomeDemoPerson(Number(event.target.value)))}
          >
            {demo.data.people.map((person) => (
              <option key={person.id} value={person.id}>
                {person.name} ({ROLE_LABELS[person.role].toLowerCase()})
              </option>
            ))}
          </Select>
        </label>
      </div>
    </aside>
  )
}
