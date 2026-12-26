import { useState } from 'react'

import { ApiError } from '../../services/apiClient'
import { userService } from '../../services/userService'
import type { Role, UserResponse } from '../../services/types'

interface Props {
  /** Absent means create. */
  user?: UserResponse
  onClose: () => void
  onSaved: () => void
}

const ROLES: Role[] = ['EMPLOYEE', 'MANAGER', 'ADMIN']

export function UserDialog({ user, onClose, onSaved }: Props) {
  const editing = user !== undefined

  const [fullName, setFullName] = useState(user?.fullName ?? '')
  const [email, setEmail] = useState(user?.email ?? '')
  const [password, setPassword] = useState('')
  const [role, setRole] = useState<Role>(user?.role ?? 'EMPLOYEE')
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    setError(null)
    setSaving(true)
    try {
      if (editing) {
        await userService.update(user.id, fullName, email)
        // Role is a separate endpoint, so only call it when it changed.
        if (role !== user.role) await userService.updateRole(user.id, role)
      } else {
        await userService.create(fullName, email, password, role)
      }
      onSaved()
    } catch (caught) {
      setError(caught instanceof ApiError ? caught.message : 'Could not save.')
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
        <h2>{editing ? 'Edit user' : 'New user'}</h2>
        {editing && (
          <p className="modal-sub">
            Changing the email signs this user out: the token identifies them
            by it.
          </p>
        )}

        {error && (
          <p className="alert alert-error" role="alert">
            {error}
          </p>
        )}

        <label htmlFor="fullName">Full name</label>
        <input
          id="fullName"
          required
          maxLength={120}
          value={fullName}
          onChange={(event) => setFullName(event.target.value)}
        />

        <label htmlFor="email">Email</label>
        <input
          id="email"
          type="email"
          required
          maxLength={180}
          value={email}
          onChange={(event) => setEmail(event.target.value)}
        />

        {!editing && (
          <>
            <label htmlFor="password">Initial password</label>
            <input
              id="password"
              type="password"
              required
              minLength={8}
              maxLength={100}
              autoComplete="new-password"
              value={password}
              onChange={(event) => setPassword(event.target.value)}
            />
            <p className="field-hint">
              At least 8 characters. Tell the user out of band and have them
              change it.
            </p>
          </>
        )}

        <label htmlFor="role">Role</label>
        <select
          id="role"
          value={role}
          onChange={(event) => setRole(event.target.value as Role)}
        >
          {ROLES.map((option) => (
            <option key={option} value={option}>
              {option}
            </option>
          ))}
        </select>

        <div className="modal-actions">
          <button type="button" className="link-button" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" className="primary-button" disabled={saving}>
            {saving ? 'Saving…' : editing ? 'Save' : 'Create'}
          </button>
        </div>
      </form>
    </div>
  )
}
