import { api } from './apiClient'
import type {
  ApprovalResponse,
  ApprovalStatus,
  Page,
  ReviewerResponse,
} from './types'

export const approvalService = {
  /**
   * Who an approval may be assigned to. Unlike the rest of the user
   * endpoints this is open to any signed-in user, because an employee
   * cannot submit for review without knowing who can review.
   */
  reviewers: () => api.get<ReviewerResponse[]>('/api/users/reviewers'),

  submit: (documentId: number, assignedToId: number, note: string) =>
    api.post<ApprovalResponse>('/api/approvals', {
      documentId,
      assignedToId,
      note: note || null,
    }),

  /** The server scopes this by role: reviewers see their queue, owners theirs. */
  list: (status: ApprovalStatus | '', page: number) => {
    const params = new URLSearchParams({ page: String(page), size: '20' })
    if (status) params.set('status', status)
    return api.get<Page<ApprovalResponse>>(`/api/approvals?${params}`)
  },

  historyFor: (documentId: number) =>
    api.get<ApprovalResponse[]>(`/api/approvals/document/${documentId}`),

  approve: (id: number, comments: string) =>
    api.post<ApprovalResponse>(`/api/approvals/${id}/approve`, {
      comments: comments || null,
    }),

  /** The server requires comments here; the dialog enforces it too. */
  reject: (id: number, comments: string) =>
    api.post<ApprovalResponse>(`/api/approvals/${id}/reject`, { comments }),
}
