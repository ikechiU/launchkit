import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider } from 'react-router'
import type { Activity, Member, PlanUsage, Role, Workspace } from '@/api'
import { restoreSession } from '@/auth/session'
import { routes } from './routes'

const ana = { id: 1, email: 'ana@example.org', fullName: 'Ana', demo: false }
let me = ana
let workspaces: Workspace[]
const goTo = vi.hoisted(() => vi.fn())
vi.mock('@/lib/goTo', () => ({ goTo }))
let members: Member[]
let sent: string[]
let signedOut = false
let log: Activity[]
let usage: PlanUsage
let previewed: () => Response

/** A small stand-in for the server. */
async function server(input: RequestInfo | URL, init?: RequestInit) {
  const request = input instanceof Request ? input : new Request(new URL(input, location.href), init)
  const path = new URL(request.url).pathname.replace('/api/v1', '')
  const text = request.method === 'GET' ? '' : await request.text()
  if (request.method !== 'GET' && !path.startsWith('/auth')) sent.push(`${request.method} ${path} ${text}`.trim())
  if (path === '/auth/register' || path === '/auth/forgot') return new Response(null, { status: 204 })
  if (path === '/auth/reset') return Response.json({ detail: 'This link has expired.' }, { status: 410 })
  if (path === '/auth/confirm' || path === '/auth/invited') {
    sent.push(`${path} ${text}`)
    return Response.json({ accessToken: 't', expiresIn: 900, user: ana })
  }
  if (path === '/auth/demo' || path === '/auth/demo/join') return Response.json({ accessToken: 't', expiresIn: 900, user: { ...ana, demo: true } })
  if (path === '/auth/demo/people/2') return Response.json({ accessToken: 't2', expiresIn: 900, user: { ...ana, id: 2, fullName: 'Ben', demo: true } })
  if (path === '/demo') return Response.json({ expiresAt: '2026-12-27T10:00:00Z', people: [{ id: 1, name: 'Ana', role: 'OWNER' }, { id: 2, name: 'Ben', role: 'MEMBER' }] })
  if (path === '/auth/refresh') return signedOut ? new Response(null, { status: 401 }) : Response.json({ accessToken: 't', expiresIn: 900, user: me })
  if (path === '/workspaces' && request.method === 'POST') return Response.json({ id: 'new', name: JSON.parse(text).name, role: 'OWNER' })
  if (path === '/workspaces') return Response.json(workspaces)
  if (path.endsWith('/members')) return Response.json(members)
  if (path.endsWith('/invites')) return request.method === 'GET' ? Response.json([]) : new Response(null, { status: 204 })
  if (path.endsWith('/plan') && request.method === 'GET') return Response.json(usage)
  if (path.endsWith('/plan')) return Response.json({ url: usage.paid ? null : 'https://checkout.stripe.com/x' })
  if (path.endsWith('/portal')) return Response.json({ url: 'https://billing.stripe.com/x' })
  if (path.endsWith('/activity')) return Response.json(log)
  if (path === '/invites/preview') return previewed()
  if (path === '/invites/accept') return Response.json({ workspace: 'a' })
  if (path.endsWith('/projects')) return Response.json([])
  if (path.endsWith('/members/1')) return Response.json({ detail: 'A workspace needs an owner.' }, { status: 409 })
  return new Response(null, { status: 204 })
}

const member = (userId: number, fullName: string, role: Role): Member => ({ userId, fullName, role, email: `${fullName}@example.org`, joinedAt: '2026-12-24T10:00:00Z' })

async function open(path: string) {
  await restoreSession()
  render(<RouterProvider router={createMemoryRouter(routes, { initialEntries: [path] })} />)
}

beforeEach(() => {
  goTo.mockClear()
  me = ana
  signedOut = false
  sent = []
  log = []
  usage = {
    plan: 'PRO',
    members: 3,
    invites: 1,
    projects: 5,
    paid: { renewsAt: '2027-01-25T10:00:00Z', ending: false, pastDue: false },
    canPay: true,
    offers: [
      { plan: 'FREE', name: 'Free', dollarsAMonth: 0, people: 3, projects: 3 },
      { plan: 'PRO', name: 'Pro', dollarsAMonth: 19, people: 10, projects: 50 },
      { plan: 'BUSINESS', name: 'Business', dollarsAMonth: 49, people: 50, projects: null },
    ],
  }
  sessionStorage.clear()
  previewed = () => Response.json({ workspace: 'Acme', email: me.email, role: 'MEMBER', invitedBy: 'Ben', demo: false })
  workspaces = [{ id: 'a', name: 'Acme', role: 'OWNER' }]
  members = [member(1, 'Ana', 'OWNER'), member(2, 'Ben', 'MEMBER')]
  vi.stubGlobal('fetch', server)
  vi.stubGlobal('confirm', () => true)
})
afterEach(() => vi.unstubAllGlobals())

test('a new workspace opens as soon as it is made', async () => {
  workspaces = []
  await open('/app')
  expect(await screen.findByRole('heading', { name: 'Make your first workspace' })).toBeInTheDocument()
  await userEvent.type(screen.getByLabelText('Name'), 'Globex')
  await userEvent.click(screen.getByRole('button', { name: 'Create workspace' }))
  expect(await screen.findByRole('heading', { name: 'Globex' })).toBeInTheDocument()
  expect(await screen.findByText('No projects yet')).toBeInTheDocument()
})

test('an owner changes a role, and a refusal is explained', async () => {
  await open('/app/w/a/people')
  await userEvent.selectOptions(await screen.findByLabelText('Role of Ben'), 'ADMIN')
  expect(sent).toEqual(['PATCH /workspaces/a/members/2 {"role":"ADMIN"}'])
  await userEvent.click(screen.getByRole('button', { name: 'Leave' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('A workspace needs an owner.')
})

test('a member sees people without the controls, and no settings', async () => {
  workspaces = [{ id: 'a', name: 'Acme', role: 'MEMBER' }]
  members = [member(1, 'Ana', 'MEMBER'), member(2, 'Ben', 'OWNER')]
  await open('/app/w/a/people')
  expect(await screen.findByText('Ben')).toBeInTheDocument()
  expect(within(screen.getByRole('main')).queryByRole('combobox')).not.toBeInTheDocument()
  expect(screen.queryByRole('button', { name: /Remove/ })).not.toBeInTheDocument()
  await userEvent.click(screen.getByRole('link', { name: 'Settings' }))
  expect(await screen.findByText(/Only admins and owners/)).toBeInTheDocument()
})

test('someone else’s workspace shows nothing', async () => {
  await open('/app/w/other')
  expect(await screen.findByText(/don’t have access to it/)).toBeInTheDocument()
})

test('a workspace is deleted only after typing its name', async () => {
  await open('/app/w/a/settings')
  const button = await screen.findByRole('button', { name: 'Delete workspace' })
  expect(button).toBeDisabled()
  await userEvent.type(screen.getByLabelText(/to confirm/), 'Acme')
  await userEvent.click(button)
  expect(await screen.findByRole('heading', { name: 'Your workspaces' })).toBeInTheDocument()
  expect(sent).toEqual(['DELETE /workspaces/a'])
})

test('in a demo, an invite says where to read it', async () => {
  me = { ...ana, demo: true }
  await open('/app/w/a/people')
  await userEvent.type(await screen.findByLabelText('Email'), 'cleo@example.org')
  await userEvent.click(screen.getByRole('button', { name: 'Send invite' }))
  expect(await screen.findByRole('link', { name: 'read it under Emails' })).toHaveAttribute('href', '/app/w/a/emails')
  expect(sent).toEqual(['POST /workspaces/a/invites {"email":"cleo@example.org","role":"MEMBER"}'])
})

test('an invite is accepted, and its token is forgotten', async () => {
  await open('/invite#secret')
  await userEvent.click(await screen.findByRole('button', { name: 'Join as member' }))
  expect(await screen.findByRole('heading', { name: 'Acme' })).toBeInTheDocument()
  expect(sent).toContain('POST /invites/accept {"token":"secret"}')
  expect(sessionStorage).toHaveLength(0)
})

test('an invite for another address can’t be accepted', async () => {
  previewed = () => Response.json({ workspace: 'Acme', email: 'someone@example.org', role: 'ADMIN', invitedBy: null, demo: false })
  await open('/invite#secret')
  expect(await screen.findByText(/this invite is for another address/)).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: /Join/ })).not.toBeInTheDocument()
})

test('an expired invite says so', async () => {
  previewed = () => Response.json({ detail: 'This invite has expired. Ask for a new one.' }, { status: 410 })
  await open('/invite#secret')
  expect(await screen.findByText('This invite has expired. Ask for a new one.')).toBeInTheDocument()
})

test('the log reads as sentences', async () => {
  const entry = { person: null, subject: null, role: null, at: '2026-12-24T10:00:00Z' }
  log = [
    { ...entry, id: 2, actor: 'Ana', action: 'ROLE_CHANGED', person: 'Ben', role: 'ADMIN' },
    { ...entry, id: 1, actor: null, action: 'PROJECT_DELETED', subject: 'Plan' },
  ]
  await open('/app/w/a/activity')
  expect((await screen.findAllByRole('listitem')).map((item) => item.querySelector('p')?.textContent)).toEqual([
    'Ana changed the role of Ben to admin',
    'Someone who has left LaunchKit deleted the project “Plan”',
  ])
})

test('moving to a smaller plan says what is over the limit, and that nothing is deleted', async () => {
  const asked = vi.fn(() => true)
  vi.stubGlobal('confirm', asked)
  await open('/app/w/a/plan')
  expect(await screen.findByText('4 of 10')).toBeInTheDocument()
  expect(screen.getByText('5 of 50')).toBeInTheDocument()
  await userEvent.click(screen.getByRole('button', { name: 'Change to Free' }))
  expect(asked).toHaveBeenCalledWith(expect.stringMatching(/4 people, counting invites and 5 projects, more than Free allows\. Nothing is deleted/))
  expect(sent).toEqual(['POST /workspaces/a/plan {"plan":"FREE"}'])
})

test('a member sees the plan but can’t change it', async () => {
  workspaces = [{ id: 'a', name: 'Acme', role: 'MEMBER' }]
  await open('/app/w/a/plan')
  expect(await screen.findByText('Only an owner can change the plan.')).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: /Change to/ })).not.toBeInTheDocument()
})

test('a first paid plan is paid for at Stripe', async () => {
  usage = { ...usage, plan: 'FREE', paid: null }
  await open('/app/w/a/plan')
  await userEvent.click(await screen.findByRole('button', { name: 'Change to Pro' }))
  expect(goTo).toHaveBeenCalledWith('https://checkout.stripe.com/x')
})

test('coming back from Stripe asks for the news once', async () => {
  await open('/app/w/a/plan?paid')
  expect(await screen.findByText('Thank you. This workspace is now on Pro.')).toBeInTheDocument()
  expect(sent).toEqual(['POST /workspaces/a/plan/refresh'])
})

test('a cancelled plan can be kept', async () => {
  usage.paid!.ending = true
  await open('/app/w/a/plan')
  expect(await screen.findByText(/Pro ends on Jan 25, 2027/)).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: 'Change to Free' })).not.toBeInTheDocument()
  await userEvent.click(screen.getByRole('button', { name: 'Keep Pro' }))
  expect(sent).toEqual(['POST /workspaces/a/plan {"plan":"PRO"}'])
})

test('a failed payment is shown, with the way to fix it', async () => {
  usage.paid!.pastDue = true
  await open('/app/w/a/plan')
  expect(await screen.findByText(/The last payment failed/)).toBeInTheDocument()
  await userEvent.click(screen.getByRole('button', { name: 'Invoices and card' }))
  expect(goTo).toHaveBeenCalledWith('https://billing.stripe.com/x')
})

test('without payments there is nothing to click', async () => {
  usage = { ...usage, plan: 'FREE', paid: null, canPay: false }
  await open('/app/w/a/plan')
  expect(await screen.findByText(/Payments aren’t connected here/)).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: /Change to/ })).not.toBeInTheDocument()
})

test('one click starts a demo, and the visitor can look through other eyes', async () => {
  signedOut = true
  await open('/')
  await userEvent.click(await screen.findByRole('button', { name: 'Try the live demo' }))
  expect(await screen.findByRole('heading', { name: 'Your workspaces' })).toBeInTheDocument()
  expect(await screen.findByText(/with everything in it deleted after Dec 27, 2026/)).toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'Leave demo' })).toBeInTheDocument()

  await userEvent.selectOptions(screen.getByLabelText('View as'), 'Ben (member)')
  expect(await screen.findByDisplayValue('Ben (member)')).toBeInTheDocument()
})

test('signing up starts with an email, and the link finishes it', async () => {
  signedOut = true
  await open('/register')
  await userEvent.type(await screen.findByLabelText('Email'), 'ana@example.org')
  await userEvent.click(screen.getByRole('button', { name: 'Email me a link' }))
  expect(await screen.findByRole('heading', { name: 'Check your email' })).toBeInTheDocument()
  expect(screen.getByText('We wrote to ana@example.org.')).toBeInTheDocument()
})

test('the sign-up link asks for a name and password, then forgets itself', async () => {
  signedOut = true
  await open('/confirm#secret')
  await userEvent.type(await screen.findByLabelText('Full name'), 'Ana')
  await userEvent.type(screen.getByLabelText('Password'), 'short')
  await userEvent.click(screen.getByRole('button', { name: 'Create account' }))
  expect(await screen.findByText('Use at least 10 characters.')).toBeInTheDocument()
  await userEvent.type(screen.getByLabelText('Password'), ' but longer')
  await userEvent.click(screen.getByRole('button', { name: 'Create account' }))
  expect(await screen.findByRole('heading', { name: 'Your workspaces' })).toBeInTheDocument()
  expect(sent).toEqual(['/auth/confirm {"token":"secret","fullName":"Ana","password":"short but longer"}'])
  expect(sessionStorage).toHaveLength(0)
})

test('someone new joins from the invite without a second email', async () => {
  signedOut = true
  await open('/invite#secret')
  await userEvent.click(await screen.findByRole('button', { name: 'I’m new here' }))
  await userEvent.type(screen.getByLabelText('Full name'), 'Ana')
  await userEvent.type(screen.getByLabelText('Password'), 'long enough')
  await userEvent.click(screen.getByRole('button', { name: 'Create account' }))
  await userEvent.click(await screen.findByRole('button', { name: 'Join as member' }))
  expect(await screen.findByRole('heading', { name: 'Acme' })).toBeInTheDocument()
})

test('an invite in a demo is accepted with one click', async () => {
  previewed = () => Response.json({ workspace: 'Acme', email: 'sam@example.com', role: 'MEMBER', invitedBy: 'Ana', demo: true })
  await open('/invite#secret')
  await userEvent.click(await screen.findByRole('button', { name: 'Join as sam@example.com' }))
  expect(await screen.findByLabelText('View as')).toBeInTheDocument()
})

test('a dead password link says so', async () => {
  signedOut = true
  await open('/reset#old')
  await userEvent.type(await screen.findByLabelText('New password'), 'long enough')
  await userEvent.click(screen.getByRole('button', { name: 'Save and sign in' }))
  expect(await screen.findByText('This link has expired.')).toBeInTheDocument()
  expect(screen.getByRole('link', { name: 'Get a new one' })).toHaveAttribute('href', '/forgot')
})

test('deleting the account needs the password, and signs out', async () => {
  await open('/app/account')
  const button = await screen.findByRole('button', { name: 'Delete my account' })
  expect(button).toBeDisabled()
  await userEvent.type(screen.getByLabelText('Your password, to confirm'), 'secret words')
  await userEvent.click(button)
  expect(await screen.findByText('Your account and data are deleted.')).toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'Try the live demo' })).toBeInTheDocument()
  expect(sent).toEqual(['POST /me/delete {"password":"secret words"}'])
})

test('real accounts see nothing of the demo', async () => {
  await open('/app')
  expect(await screen.findByRole('button', { name: 'Sign out' })).toBeInTheDocument()
  expect(screen.queryByLabelText('View as')).not.toBeInTheDocument()
  await userEvent.click(await screen.findByRole('link', { name: /Acme/ }))
  await userEvent.click(await screen.findByRole('link', { name: 'People' }))
  await userEvent.type(await screen.findByLabelText('Email'), 'cleo@example.org')
  await userEvent.click(screen.getByRole('button', { name: 'Send invite' }))
  expect(await screen.findByText('The invite is on its way to cleo@example.org.')).toBeInTheDocument()
  expect(screen.queryByRole('link', { name: 'Emails' })).not.toBeInTheDocument()
})
