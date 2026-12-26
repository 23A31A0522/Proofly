import { api } from './apiClient'
import type { LoginResponse, UserResponse } from './types'

export const authService = {
  /**
   * skipAuthRedirect matters here: a wrong password is a 401, but it must not
   * be treated as an expired session and trigger a global logout.
   */
  login: (email: string, password: string) =>
    api.post<LoginResponse>('/api/auth/login', { email, password }, {
      skipAuthRedirect: true,
    }),

  register: (fullName: string, email: string, password: string) =>
    api.post<UserResponse>('/api/auth/register', { fullName, email, password }, {
      skipAuthRedirect: true,
    }),

  currentUser: () => api.get<UserResponse>('/api/users/me'),
}
