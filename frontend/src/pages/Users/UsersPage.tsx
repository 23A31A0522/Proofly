import { useCallback, useEffect, useState } from 'react'

import { ResetPasswordDialog } from '../../components/users/ResetPasswordDialog'
import { UserDialog } from '../../components/users/UserDialog'
import { useAuth } from '../../hooks/useAuth'
import { ApiError } from '../../services/apiClient'
import { userService } from '../../services/userService'
import type { Role, UserResponse } from '../../services/types'

export function UsersPage() {
  const { user: currentUser } = useAuth()

  const [users, setUsers] = useState<UserResponse[]>([])
  const [search, setSearch] = useState('')
  const [role, setRole] = useState<Role | ''>('')
  const [active, setActive] = useState('')
  const [page, setPage] = useState(0)
  const [totalPages, setTotalPages] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<number | null>(null)

  const [editing, setEditing] = useState<UserResponse | null>(null)
  const [creating, setCreating] = useState(false)
  const [resetting, setResetting] = useState<UserResponse | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  const load = useCallback(async () => {
    setLoading(true)
    setError(null)
    try {
      const result = await userService.list(search, role, active, page)
      setUsers(result.content)
      setTotalPages(result.totalPages)
    } catch (caught) {
      setError(caught instanceof ApiError ? caught.message : 'Could not load users.')
    } finally {
      setLoading(false)
    }
  }, [search, role, active, page])

  // Debounced so typing a name does not fire a request per keystroke.
  useEffect(() => {
    const timer = window.setTimeout(load, 250)
    return () => window.clearTimeout(timer)
  }, [load])

  async function toggleActive(target: UserResponse) {
    setBusyId(target.id)
    setError(null)
    try {
      await userService.setActive(target.id, !target.active)
      await load()
    } catch (caught) {
      // The server refuses an admin deactivating themselves; its wording is
      // better than anything guessed here.
      setError(caught instanceof ApiError ? caught.message : 'Could not update.')
    } finally {
      setBusyId(null)
    }
  }

  return (
    <section>
      <div className="page-head">
        <div>
          <h1>Users</h1>
          <p className="page-sub">Accounts, roles and access.</p>
        </div>
        <div className="head-actions">
          <button
            type="button"
            className="primary-button"
            onClick={() => setCreating(true)}
          >
            New user
          </button>
        </div>
      </div>

      <div className="filters">
        <input
          type="search"
          placeholder="Search by name or email…"
          value={search}
          onChange={(event) => {
            setSearch(event.target.value)
            setPage(0)
          }}
        />
        <select
          value={role}
          onChange={(event) => {
            setRole(event.target.value as Role | '')
            setPage(0)
          }}
          aria-label="Filter by role"
        >
          <option value="">Any role</option>
          <option value="EMPLOYEE">Employee</option>
          <option value="MANAGER">Manager</option>
          <option value="ADMIN">Admin</option>
        </select>
        <select
          value={active}
          onChange={(event) => {
            setActive(event.target.value)
            setPage(0)
          }}
          aria-label="Filter by status"
        >
          <option value="">Any status</option>
          <option value="true">Active</option>
          <option value="false">Deactivated</option>
        </select>
      </div>

      {notice && <p className="notice">{notice}</p>}
      {error && (
        <p className="alert alert-error" role="alert">
          {error}
        </p>
      )}

      {loading ? (
        <p className="centered-note">Loading…</p>
      ) : users.length === 0 ? (
        <p className="centered-note">No users match that.</p>
      ) : (
        <table className="data-table">
          <thead>
            <tr>
              <th>Name</th>
              <th>Email</th>
              <th>Role</th>
              <th>Status</th>
              <th />
            </tr>
          </thead>
          <tbody>
            {users.map((row) => {
              const isSelf = row.id === currentUser?.id
              return (
                <tr key={row.id}>
                  <td>
                    <span className="doc-title">{row.fullName}</span>
                    {isSelf && <span className="current-tag">you</span>}
                  </td>
                  <td className="date-cell">{row.email}</td>
                  <td>
                    <span className={`status-badge status-${row.role.toLowerCase()}`}>
                      {row.role}
                    </span>
                  </td>
                  <td>
                    <span
                      className={`status-badge status-${row.active ? 'approved' : 'archived'}`}
                    >
                      {row.active ? 'ACTIVE' : 'DEACTIVATED'}
                    </span>
                  </td>
                  <td className="row-actions">
                    <button
                      type="button"
                      className="link-button"
                      onClick={() => setEditing(row)}
                    >
                      Edit
                    </button>
                    <button
                      type="button"
                      className="link-button"
                      onClick={() => setResetting(row)}
                    >
                      Reset password
                    </button>
                    {/* Deactivating yourself is refused server-side; not
                        offering it is friendlier than a 403. */}
                    {!isSelf && (
                      <button
                        type="button"
                        className={`link-button${row.active ? ' link-danger' : ''}`}
                        disabled={busyId === row.id}
                        onClick={() => toggleActive(row)}
                      >
                        {row.active ? 'Deactivate' : 'Reactivate'}
                      </button>
                    )}
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      )}

      {totalPages > 1 && (
        <div className="pager">
          <button
            type="button"
            className="ghost-button"
            disabled={page === 0}
            onClick={() => setPage((current) => current - 1)}
          >
            Previous
          </button>
          <span className="micro">
            Page {page + 1} of {totalPages}
          </span>
          <button
            type="button"
            className="ghost-button"
            disabled={page >= totalPages - 1}
            onClick={() => setPage((current) => current + 1)}
          >
            Next
          </button>
        </div>
      )}

      {(creating || editing) && (
        <UserDialog
          user={editing ?? undefined}
          onClose={() => {
            setCreating(false)
            setEditing(null)
          }}
          onSaved={() => {
            setCreating(false)
            setEditing(null)
            void load()
          }}
        />
      )}

      {resetting && (
        <ResetPasswordDialog
          user={resetting}
          onClose={() => setResetting(null)}
          onReset={() => {
            setNotice(`Password reset for ${resetting.fullName}.`)
            setResetting(null)
          }}
        />
      )}
    </section>
  )
}
