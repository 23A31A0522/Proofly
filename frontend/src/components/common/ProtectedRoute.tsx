import { Navigate, useLocation } from 'react-router-dom'
import type { ReactNode } from 'react'

import { useAuth } from '../../hooks/useAuth'
import type { Role } from '../../services/types'

interface Props {
  children: ReactNode
  /** When given, the signed-in user must hold one of these roles. */
  allow?: Role[]
}

/**
 * Gate for authenticated routes.
 *
 * This hides UI; it does not secure anything. Every rule enforced here is also
 * enforced on the server, which is what actually protects the data -- a user
 * can always call the API directly.
 */
export function ProtectedRoute({ children, allow }: Props) {
  const { user, loading } = useAuth()
  const location = useLocation()

  // Redirecting before /me has answered would bounce a signed-in user to the
  // login page on every refresh.
  if (loading) {
    return <p className="centered-note">Loading…</p>
  }

  if (!user) {
    // Remember where they were headed so login can return them there.
    return <Navigate to="/login" replace state={{ from: location }} />
  }

  if (allow && !allow.includes(user.role)) {
    return <Navigate to="/documents" replace />
  }

  return <>{children}</>
}
