import { createContext, useCallback, useEffect, useMemo, useState } from 'react'
import type { ReactNode } from 'react'

import { onUnauthorized, tokenStore } from '../services/apiClient'
import { authService } from '../services/authService'
import type { UserResponse } from '../services/types'

export interface AuthState {
  user: UserResponse | null
  /** True until the stored token has been checked against the server. */
  loading: boolean
  login: (email: string, password: string) => Promise<void>
  logout: () => void
}

export const AuthContext = createContext<AuthState | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<UserResponse | null>(null)
  const [loading, setLoading] = useState(true)

  const logout = useCallback(() => {
    tokenStore.clear()
    setUser(null)
  }, [])

  /**
   * A stored token is not evidence of a valid session: it may have expired, or
   * the account may have been deactivated since. The only way to know is to ask
   * the server, so the app stays in a loading state until /me answers.
   */
  useEffect(() => {
    if (!tokenStore.get()) {
      setLoading(false)
      return
    }

    let cancelled = false

    authService
      .currentUser()
      .then((me) => {
        if (!cancelled) setUser(me)
      })
      .catch(() => {
        if (!cancelled) {
          tokenStore.clear()
          setUser(null)
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })

    return () => {
      cancelled = true
    }
  }, [])

  // Any request rejected with 401 ends the session, wherever it came from.
  useEffect(() => onUnauthorized(logout), [logout])

  const login = useCallback(async (email: string, password: string) => {
    const result = await authService.login(email, password)
    tokenStore.set(result.accessToken)

    // Fetch the full profile rather than trusting the login response: the
    // server is the authority on the role, and the UI must never infer it.
    setUser(await authService.currentUser())
  }, [])

  const value = useMemo<AuthState>(
    () => ({ user, loading, login, logout }),
    [user, loading, login, logout],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
