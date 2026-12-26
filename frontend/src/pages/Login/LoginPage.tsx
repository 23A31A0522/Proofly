import { useState } from 'react'
import { Navigate, useLocation, useNavigate } from 'react-router-dom'

import { useAuth } from '../../hooks/useAuth'
import { ApiError } from '../../services/apiClient'

export function LoginPage() {
  const { user, loading, login } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()

  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  if (loading) {
    return <p className="centered-note">Loading…</p>
  }

  // Already signed in: never show the form again.
  if (user) {
    return <Navigate to="/documents" replace />
  }

  const redirectTo =
    (location.state as { from?: { pathname: string } } | null)?.from?.pathname ??
    '/documents'

  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    setError(null)
    setSubmitting(true)

    try {
      await login(email, password)
      navigate(redirectTo, { replace: true })
    } catch (caught) {
      // The server says only "Invalid email or password" for every failure
      // reason, deliberately: which of the two was wrong is not the caller's
      // business, and saying would confirm whether an account exists.
      setError(
        caught instanceof ApiError
          ? caught.message
          : 'Could not reach the server. Is the backend running?',
      )
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="auth-screen">
      <form className="auth-card" onSubmit={handleSubmit}>
        <span className="auth-mark" aria-hidden="true" />
        <h1>Proofly</h1>
        <p className="auth-subtitle">Sign in to continue</p>

        {error && (
          <p className="alert alert-error" role="alert">
            {error}
          </p>
        )}

        <label htmlFor="email">Email</label>
        <input
          id="email"
          type="email"
          autoComplete="username"
          required
          value={email}
          onChange={(event) => setEmail(event.target.value)}
        />

        <label htmlFor="password">Password</label>
        <input
          id="password"
          type="password"
          autoComplete="current-password"
          required
          value={password}
          onChange={(event) => setPassword(event.target.value)}
        />

        <button type="submit" className="primary-button" disabled={submitting}>
          {submitting ? 'Signing in…' : 'Sign in'}
        </button>
      </form>
    </div>
  )
}
