import { api } from './apiClient'
import type { NotificationResponse, Page } from './types'

export const notificationService = {
  /** Always the caller's own; the endpoints take no user id. */
  list: (unreadOnly: boolean) =>
    api.get<Page<NotificationResponse>>(
      `/api/notifications?unreadOnly=${unreadOnly}&size=20`,
    ),

  unreadCount: () =>
    api.get<{ count: number }>('/api/notifications/unread-count'),

  markRead: (id: number) =>
    api.patch<NotificationResponse>(`/api/notifications/${id}/read`),

  markAllRead: () =>
    api.post<{ updated: number }>('/api/notifications/read-all'),
}
