import { Navigate, Route, Routes } from 'react-router-dom'

import { AppLayout } from '../components/layout/AppLayout'
import { ProtectedRoute } from '../components/common/ProtectedRoute'
import { ApprovalsPage } from '../pages/Approvals/ApprovalsPage'
import { AuditPage } from '../pages/Audit/AuditPage'
import { DocumentDetailPage } from '../pages/Documents/DocumentDetailPage'
import { DocumentsPage } from '../pages/Documents/DocumentsPage'
import { LoginPage } from '../pages/Login/LoginPage'
import { UsersPage } from '../pages/Users/UsersPage'

export function AppRoutes() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />

      <Route
        element={
          <ProtectedRoute>
            <AppLayout />
          </ProtectedRoute>
        }
      >
        <Route path="/documents" element={<DocumentsPage />} />
        <Route path="/documents/:id" element={<DocumentDetailPage />} />
        <Route path="/approvals" element={<ApprovalsPage />} />

        {/* Admin-only in the UI; every endpoint behind them is @PreAuthorize
            guarded as well, so this is convenience and not the control. */}
        <Route
          path="/users"
          element={
            <ProtectedRoute allow={['ADMIN']}>
              <UsersPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="/audit"
          element={
            <ProtectedRoute allow={['ADMIN']}>
              <AuditPage />
            </ProtectedRoute>
          }
        />
      </Route>

      <Route path="/" element={<Navigate to="/documents" replace />} />
      <Route path="*" element={<Navigate to="/documents" replace />} />
    </Routes>
  )
}
