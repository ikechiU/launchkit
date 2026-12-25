import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import '@/index.css'
import App from '@/App'
import { restoreSession } from '@/auth/session'
import { watchTheme } from '@/lib/theme'

watchTheme()

// Resume the session from the refresh cookie before anything asks who is signed in.
void restoreSession()

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
)
