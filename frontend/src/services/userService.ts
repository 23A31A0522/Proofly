import { api } from './apiClient'
import type { Page, Role, UserResponse } from './types'

export const userService = {
  list: (search: string, role: Role | '', active: string, page: number) => {
    const params = new URLSearchParams({ page: String(page), size: '20' })
    if (search) params.set('search', search)
    if (role) params.set('role', role)
    if (active) params.set('active', active)
    return api.get<Page<UserResponse>>(`/api/users?${params}`)
  },

  create: (fullName: string, email: string, password: string, role: Role) =>
    api.post<UserResponse>('/api/users', { fullName, email, password, role }),

  update: (id: number, fullName: string, email: string) =>
    api.put<UserResponse>(`/api/users/${id}`, { fullName, email }),

  updateRole: (id: number, role: Role) =>
    api.patch<UserResponse>(`/api/users/${id}/role`, { role }),

  setActive: (id: number, active: boolean) =>
    api.patch<UserResponse>(`/api/users/${id}/status`, { active }),

  /**
   * Administrative reset. The new password is sent once and never comes back
   * in any response.
   */
  resetPassword: (id: number, newPassword: string) =>
    api.patch<UserResponse>(`/api/users/${id}/password`, { newPassword }),
}
