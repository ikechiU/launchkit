import { ApiError, authFetch, readProblem } from '@/auth/session'

export type Role = 'MEMBER' | 'ADMIN' | 'OWNER'
/** `demo` marks a made-up person in a visitor's demo. */
export type Me = { id: number; email: string; fullName: string; demo: boolean }
/** `role` is what the person started as. */
export type Demo = { expiresAt: string; people: { id: number; name: string; role: Role }[] }
export type AuthResponse = { accessToken: string; expiresIn: number; user: Me }
/** RFC 7807. `errors` maps a form field to its message. */
export type Problem = { status?: number; title?: string; detail?: string; errors?: Record<string, string> }
export type Workspace = { id: string; name: string; role: Role }
export type Member = { userId: number; fullName: string; email: string; role: Role; joinedAt: string }
export type Project = { id: string; name: string; createdBy: string | null; createdAt: string }

export type InvitedRole = Exclude<Role, 'OWNER'>
export type Invite = { id: string; email: string; role: InvitedRole; invitedBy: string | null; sentAt: string; expiresAt: string }
export type InvitePreview = { workspace: string; email: string; role: InvitedRole; invitedBy: string | null; demo: boolean }
export type Email = { id: number; recipient: string; subject: string; body: string; link: string; at: string }
export type Activity = {
  id: number
  /** Null once that person's account is deleted, or if Stripe did it. */
  actor: string | null
  action:
    | 'WORKSPACE_CREATED'
    | 'WORKSPACE_RENAMED'
    | 'PROJECT_ADDED'
    | 'PROJECT_RENAMED'
    | 'PROJECT_DELETED'
    | 'INVITE_SENT'
    | 'INVITE_RESENT'
    | 'INVITE_CANCELLED'
    | 'MEMBER_JOINED'
    | 'ROLE_CHANGED'
    | 'MEMBER_REMOVED'
    | 'MEMBER_LEFT'
    | 'PLAN_CHANGED'
    | 'PLAN_CANCELLED'
    | 'PLAN_KEPT'
  person: string | null
  subject: string | null
  role: Role | null
  at: string
}

export type Plan = 'FREE' | 'PRO' | 'BUSINESS'
/** `people` and `projects` are the most allowed; null means no limit. */
export type Offer = { plan: Plan; name: string; dollarsAMonth: number; people: number | null; projects: number | null }
export type PlanUsage = {
  plan: Plan
  members: number
  invites: number
  projects: number
  /** The subscription, or null without one. `ending` means it stops on that day instead of renewing. */
  paid: { renewsAt: string; ending: boolean; pastDue: boolean } | null
  /** False where payments aren't set up. */
  canPay: boolean
  offers: Offer[]
}

async function call<T>(method: string, path: string, body?: unknown): Promise<T> {
  const response = await authFetch(`/api/v1${path}`, {
    method,
    headers: body === undefined ? undefined : { 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  if (!response.ok) throw new ApiError(response.status, await readProblem(response))
  return (response.status === 204 ? undefined : await response.json()) as T
}

const at = (workspace: string) => `/workspaces/${workspace}`

export const api = {
  demo: () => call<Demo>('GET', '/demo'),
  deleteAccount: (password: string) => call<void>('POST', '/me/delete', { password }),

  workspaces: () => call<Workspace[]>('GET', '/workspaces'),
  createWorkspace: (name: string) => call<Workspace>('POST', '/workspaces', { name }),
  renameWorkspace: (id: string, name: string) => call<Workspace>('PATCH', at(id), { name }),
  deleteWorkspace: (id: string) => call<void>('DELETE', at(id)),

  members: (workspace: string) => call<Member[]>('GET', `${at(workspace)}/members`),
  changeRole: (workspace: string, member: number, role: Role) => call<void>('PATCH', `${at(workspace)}/members/${member}`, { role }),
  removeMember: (workspace: string, member: number) => call<void>('DELETE', `${at(workspace)}/members/${member}`),

  invites: (workspace: string) => call<Invite[]>('GET', `${at(workspace)}/invites`),
  invite: (workspace: string, email: string, role: InvitedRole) => call<void>('POST', `${at(workspace)}/invites`, { email, role }),
  resendInvite: (workspace: string, id: string) => call<void>('POST', `${at(workspace)}/invites/${id}/resend`),
  cancelInvite: (workspace: string, id: string) => call<void>('DELETE', `${at(workspace)}/invites/${id}`),
  previewInvite: (token: string) => call<InvitePreview>('POST', '/invites/preview', { token }),
  acceptInvite: (token: string) => call<{ workspace: string }>('POST', '/invites/accept', { token }),

  plan: (workspace: string) => call<PlanUsage>('GET', `${at(workspace)}/plan`),
  changePlan: (workspace: string, plan: Plan) => call<{ url: string | null }>('POST', `${at(workspace)}/plan`, { plan }),
  refreshPlan: (workspace: string) => call<void>('POST', `${at(workspace)}/plan/refresh`),
  invoices: (workspace: string) => call<{ url: string }>('POST', `${at(workspace)}/plan/portal`),

  emails: (workspace: string) => call<Email[]>('GET', `${at(workspace)}/emails`),
  activity: (workspace: string, before?: number) => call<Activity[]>('GET', `${at(workspace)}/activity${before ? `?before=${before}` : ''}`),

  projects: (workspace: string) => call<Project[]>('GET', `${at(workspace)}/projects`),
  createProject: (workspace: string, name: string) => call<Project>('POST', `${at(workspace)}/projects`, { name }),
  renameProject: (workspace: string, id: string, name: string) => call<void>('PATCH', `${at(workspace)}/projects/${id}`, { name }),
  deleteProject: (workspace: string, id: string) => call<void>('DELETE', `${at(workspace)}/projects/${id}`),
}

export const ROLE_LABELS: Record<Role, string> = { MEMBER: 'Member', ADMIN: 'Admin', OWNER: 'Owner' }
