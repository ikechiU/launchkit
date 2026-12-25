import { useOutletContext } from 'react-router'
import type { Me, Role, Workspace } from '@/api'
import type { Load } from '@/lib/useLoad'

export type AppContext = { me: Me; workspaces: Load<Workspace[]> }
export type WorkspaceContext = AppContext & { workspace: Workspace }

export const useApp = () => useOutletContext<AppContext>()
export const useWorkspace = () => useOutletContext<WorkspaceContext>()

const ORDER: Role[] = ['MEMBER', 'ADMIN', 'OWNER']

/** For hiding what the server would refuse. The server decides. */
export const atLeast = (role: Role, needed: Role) => ORDER.indexOf(role) >= ORDER.indexOf(needed)
