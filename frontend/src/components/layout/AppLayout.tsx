import { NavLink, Outlet } from 'react-router-dom'

import { NotificationBell } from './NotificationBell'

import { useAuth } from '../../hooks/useAuth'

export function AppLayout() {
  const { user, logout } = useAuth()

  return (
    <div className="app-shell">
      <header className="app-header">
        <div className="brand">
          <span className="brand-mark" aria-hidden="true" />
          <span className="brand-text">
            <span className="brand-name">Proofly</span>
            <span className="brand-sub">Document control</span>
          </span>
        </div>

        <nav className="app-nav">
          <NavLink to="/documents">Documents</NavLink>
          {/* Everyone has a stake here: the server scopes the list so a
              reviewer sees their queue and an employee sees the reviews
              they asked for. */}
          <NavLink to="/approvals">Approvals</NavLink>
          {user?.role === 'ADMIN' && (
            <>
              <NavLink to="/users">Users</NavLink>
              <NavLink to="/audit">Audit</NavLink>
            </>
          )}
        </nav>

        <div className="app-user">
          <NotificationBell />
          <span className="user-name">{user?.fullName}</span>
          <span className={`role-badge role-${user?.role.toLowerCase()}`}>
            {user?.role}
          </span>
          <button type="button" className="link-button" onClick={logout}>
            Sign out
          </button>
        </div>
      </header>

      <main className="app-main">
        <Outlet />
      </main>
    </div>
  )
}
