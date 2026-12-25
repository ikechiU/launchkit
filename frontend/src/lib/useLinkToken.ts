import { useCallback, useEffect } from 'react'
import { useLocation, useNavigate } from 'react-router'

/**
 * The token of an emailed link: /page#token. It is taken out of the address bar and the history at once,
 * and kept in this tab until `forget` so that a reload doesn't lose it.
 */
export function useLinkToken(name: string): [token: string, forget: () => void] {
  const { hash, pathname } = useLocation()
  const navigate = useNavigate()
  const key = `launchkit-${name}`
  const token = hash.slice(1) || sessionStorage.getItem(key) || ''

  useEffect(() => {
    if (!hash) return
    sessionStorage.setItem(key, hash.slice(1))
    void navigate(pathname, { replace: true })
  }, [hash, key, navigate, pathname])

  const forget = useCallback(() => sessionStorage.removeItem(key), [key])
  return [token, forget]
}
