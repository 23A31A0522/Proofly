import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'

import { ApiError } from '../../services/apiClient'
import { auditService, type AuditFilters } from '../../services/auditService'
import { AUDIT_ACTIONS } from '../../services/types'
import type { AuditLogResponse } from '../../services/types'

const EMPTY: AuditFilters = { action: '', entityType: '', from: '', to: '' }

export function AuditPage() {
  const [entries, setEntries] = useState<AuditLogResponse[]>([])
  const [filters, setFilters] = useState<AuditFilters>(EMPTY)
  const [page, setPage] = useState(0)
  const [totalPages, setTotalPages] = useState(0)
  const [totalEntries, setTotalEntries] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(async () => {
    setLoading(true)
    setError(null)
    try {
      const result = await auditService.search(filters, page)
      setEntries(result.content)
      setTotalPages(result.totalPages)
      setTotalEntries(result.totalElements)
    } catch (caught) {
      setError(
        caught instanceof ApiError ? caught.message : 'Could not load the trail.',
      )
    } finally {
      setLoading(false)
    }
  }, [filters, page])

  useEffect(() => {
    void load()
  }, [load])

  function set<K extends keyof AuditFilters>(key: K, value: AuditFilters[K]) {
    setFilters((current) => ({ ...current, [key]: value }))
    setPage(0)
  }

  const filtered =
    filters.action !== '' ||
    filters.entityType !== '' ||
    filters.from !== '' ||
    filters.to !== ''

  return (
    <section>
      <div className="page-head">
        <div>
          <h1>Audit trail</h1>
          <p className="page-sub">
            Append-only. Entries are never edited or deleted, and the actor is
            recorded as they were at the time.
          </p>
        </div>
      </div>

      <div className="filters">
        <select
          value={filters.action}
          onChange={(event) => set('action', event.target.value)}
          aria-label="Filter by action"
        >
          <option value="">Any action</option>
          {AUDIT_ACTIONS.map((action) => (
            <option key={action} value={action}>
              {action.replace(/_/g, ' ').toLowerCase()}
            </option>
          ))}
        </select>

        <select
          value={filters.entityType}
          onChange={(event) => set('entityType', event.target.value)}
          aria-label="Filter by entity"
        >
          <option value="">Any entity</option>
          <option value="User">User</option>
          <option value="Document">Document</option>
        </select>

        <label className="sr-only" htmlFor="from">
          From date
        </label>
        <input
          id="from"
          type="date"
          value={filters.from}
          onChange={(event) => set('from', event.target.value)}
        />

        <label className="sr-only" htmlFor="to">
          To date
        </label>
        <input
          id="to"
          type="date"
          value={filters.to}
          onChange={(event) => set('to', event.target.value)}
        />

        {filtered && (
          <button
            type="button"
            className="link-button"
            onClick={() => {
              setFilters(EMPTY)
              setPage(0)
            }}
          >
            Clear
          </button>
        )}
      </div>

      {error && (
        <p className="alert alert-error" role="alert">
          {error}
        </p>
      )}

      {loading ? (
        <p className="centered-note">Loading…</p>
      ) : entries.length === 0 ? (
        <p className="centered-note">Nothing recorded for that.</p>
      ) : (
        <>
          <p className="micro trail-count">
            {totalEntries} {totalEntries === 1 ? 'entry' : 'entries'}
          </p>
          <table className="data-table">
            <thead>
              <tr>
                <th>When</th>
                <th>Action</th>
                <th>Actor</th>
                <th>Subject</th>
                <th>Details</th>
              </tr>
            </thead>
            <tbody>
              {entries.map((entry) => (
                <tr key={entry.id}>
                  <td className="date-cell">{formatWhen(entry.createdAt)}</td>
                  <td>
                    <span className={`action-tag action-${toneOf(entry.action)}`}>
                      {entry.action.replace(/_/g, ' ').toLowerCase()}
                    </span>
                  </td>
                  <td>
                    {/* Snapshotted at the time, so this can differ from the
                        user's current email or role -- that is the point. */}
                    <span className="actor-email">
                      {entry.actorEmail ?? 'anonymous'}
                    </span>
                    {entry.actorRole && (
                      <span className="doc-desc">{entry.actorRole}</span>
                    )}
                  </td>
                  <td className="version-cell">
                    {entry.entityType === 'Document' && entry.entityId ? (
                      <Link to={`/documents/${entry.entityId}`}>
                        Document {entry.entityId}
                      </Link>
                    ) : entry.entityType ? (
                      `${entry.entityType} ${entry.entityId ?? ''}`
                    ) : (
                      '—'
                    )}
                  </td>
                  <td>
                    <span className="trail-details">{entry.details ?? '—'}</span>
                    {entry.ipAddress && (
                      <span className="doc-desc">{entry.ipAddress}</span>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </>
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
    </section>
  )
}

/**
 * Three tones only. A security-relevant failure stands out, a destructive or
 * negative act is marked, everything else stays neutral -- the table would be
 * unreadable with eighteen colours in it.
 */
function toneOf(action: string): 'alert' | 'negative' | 'neutral' {
  if (action === 'LOGIN_FAILED') return 'alert'
  if (
    action === 'APPROVAL_REJECTED' ||
    action === 'USER_DEACTIVATED' ||
    action === 'DOCUMENT_ARCHIVED' ||
    action === 'USER_PASSWORD_RESET'
  ) {
    return 'negative'
  }
  return 'neutral'
}

function formatWhen(value: string): string {
  const date = new Date(value)
  return `${date.toLocaleDateString(undefined, {
    day: '2-digit',
    month: 'short',
  })} ${date.toLocaleTimeString(undefined, {
    hour: '2-digit',
    minute: '2-digit',
  })}`
}
