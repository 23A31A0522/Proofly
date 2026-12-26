import { api } from './apiClient'
import type { AuditLogResponse, Page } from './types'

export interface AuditFilters {
  action: string
  entityType: string
  from: string
  to: string
}

export const auditService = {
  search: (filters: AuditFilters, page: number) => {
    const params = new URLSearchParams({ page: String(page), size: '20' })
    if (filters.action) params.set('action', filters.action)
    if (filters.entityType) params.set('entityType', filters.entityType)
    // The server takes ISO date-times; a date input gives a bare date.
    if (filters.from) params.set('from', `${filters.from}T00:00:00`)
    if (filters.to) params.set('to', `${filters.to}T23:59:59`)
    return api.get<Page<AuditLogResponse>>(`/api/audit-logs?${params}`)
  },
}
