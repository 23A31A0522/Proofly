import { Navigate, Route, Routes } from 'react-router-dom'

import { AppLayout } from '../components/layout/AppLayout'
import { ProtectedRoute } from '../components/common/ProtectedRoute'
import { ApprovalsPage } from '../pages/Approvals/ApprovalsPage'
import { DocumentDetailPage } from '../pages/Documents/DocumentDetailPage'
import { DocumentsPage } from '../pages/Documents/DocumentsPage'
import { LoginPage } from '../pages/Login/LoginPage'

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
      </Route>

      <Route path="/" element={<Navigate to="/documents" replace />} />
      <Route path="*" element={<Navigate to="/documents" replace />} />
    </Routes>
  )
}
