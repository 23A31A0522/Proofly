import { useState } from 'react'

import { ApiError } from '../../services/apiClient'
import { userService } from '../../services/userService'
import type { UserResponse } from '../../services/types'

interface Props {
  user: UserResponse
  onClose: () => void
  onReset: () => void
}

export function ResetPasswordDialog({ user, onClose, onReset }: Props) {
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    if (password !== confirm) {
      setError('The two passwords do not match.')
      return
    }

    setError(null)
    setSaving(true)
    try {
      await userService.resetPassword(user.id, password)
      onReset()
    } catch (caught) {
      setError(caught instanceof ApiError ? caught.message : 'Could not reset.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <form
        className="modal"
        onClick={(event) => event.stopPropagation()}
        onSubmit={handleSubmit}
      >
        <h2>Reset password</h2>
        <p className="modal-sub">
          Sets a new password for {user.fullName}. They are not told: pass it on
          yourself, and have them change it.
        </p>

        {error && (
          <p className="alert alert-error" role="alert">
            {error}
          </p>
        )}

        <label htmlFor="newPassword">New password</label>
        <input
          id="newPassword"
          type="password"
          required
          minLength={8}
          maxLength={100}
          autoComplete="new-password"
          value={password}
          onChange={(event) => setPassword(event.target.value)}
        />

        <label htmlFor="confirmPassword">Confirm</label>
        <input
          id="confirmPassword"
          type="password"
          required
          minLength={8}
          maxLength={100}
          autoComplete="new-password"
          value={confirm}
          onChange={(event) => setConfirm(event.target.value)}
        />

        <p className="field-hint">
          Any session they already have stays valid until its token expires —
          the token identifies them by email, not by password.
        </p>

        <div className="modal-actions">
          <button type="button" className="link-button" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" className="primary-button" disabled={saving}>
            {saving ? 'Resetting…' : 'Reset password'}
          </button>
        </div>
      </form>
    </div>
  )
}
