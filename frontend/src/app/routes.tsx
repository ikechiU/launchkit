import type { RouteObject } from 'react-router'
import { LandingPage } from '@/pages/LandingPage'
import { NotFoundPage } from '@/pages/NotFoundPage'
import { RouteError } from '@/pages/RouteError'

/** Everything after the landing page loads on demand. */
export const routes: RouteObject[] = [
  {
    // Catches failed lazy loads (a page file renamed by a newer deploy) and render errors.
    errorElement: <RouteError />,
    children: [
      { path: '/', element: <LandingPage /> },
      { path: '/login', lazy: () => import('@/pages/LoginPage').then((m) => ({ Component: m.LoginPage })) },
      { path: '/register', lazy: () => import('@/pages/RegisterPage').then((m) => ({ Component: m.RegisterPage })) },
      { path: '/confirm', lazy: () => import('@/pages/ConfirmPage').then((m) => ({ Component: m.ConfirmPage })) },
      { path: '/forgot', lazy: () => import('@/pages/ForgotPage').then((m) => ({ Component: m.ForgotPage })) },
      { path: '/reset', lazy: () => import('@/pages/ResetPage').then((m) => ({ Component: m.ResetPage })) },
      { path: '/privacy', lazy: () => import('@/pages/PrivacyPage').then((m) => ({ Component: m.PrivacyPage })) },
      { path: '/invite', lazy: () => import('@/pages/InvitePage').then((m) => ({ Component: m.InvitePage })) },
      {
        path: '/app',
        lazy: () => import('@/app/RequireAuth').then((m) => ({ Component: m.RequireAuth })),
        children: [
          { index: true, lazy: () => import('@/app/WorkspacesPage').then((m) => ({ Component: m.WorkspacesPage })) },
          { path: 'account', lazy: () => import('@/app/AccountPage').then((m) => ({ Component: m.AccountPage })) },
          {
            path: 'w/:workspace',
            lazy: () => import('@/app/WorkspaceLayout').then((m) => ({ Component: m.WorkspaceLayout })),
            children: [
              { index: true, lazy: () => import('@/app/ProjectsPage').then((m) => ({ Component: m.ProjectsPage })) },
              { path: 'people', lazy: () => import('@/app/PeoplePage').then((m) => ({ Component: m.PeoplePage })) },
              { path: 'activity', lazy: () => import('@/app/ActivityPage').then((m) => ({ Component: m.ActivityPage })) },
              { path: 'emails', lazy: () => import('@/app/EmailsPage').then((m) => ({ Component: m.EmailsPage })) },
              { path: 'plan', lazy: () => import('@/app/PlanPage').then((m) => ({ Component: m.PlanPage })) },
              { path: 'settings', lazy: () => import('@/app/SettingsPage').then((m) => ({ Component: m.SettingsPage })) },
            ],
          },
        ],
      },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
]
