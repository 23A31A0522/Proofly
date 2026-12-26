import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'

import { DecisionDialog } from '../../components/approvals/DecisionDialog'
import { useAuth } from '../../hooks/useAuth'
import { ApiError } from '../../services/apiClient'
import { approvalService } from '../../services/approvalService'
import type { ApprovalResponse, ApprovalStatus } from '../../services/types'

export function ApprovalsPage() {
  const { user } = useAuth()

  const [approvals, setApprovals] = useState<ApprovalResponse[]>([])
  const [status, setStatus] = useState<ApprovalStatus | ''>('PENDING')
  const [page, setPage] = useState(0)
  const [totalPages, setTotalPages] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const [deciding, setDeciding] = useState<{
    approval: ApprovalResponse
    decision: 'approve' | 'reject'
  } | null>(null)

  const load = useCallback(async () => {
    setLoading(true)
    setError(null)
    try {
      const result = await approvalService.list(status, page)
      setApprovals(result.content)
      setTotalPages(result.totalPages)
    } catch (caught) {
      setError(
        caught instanceof ApiError ? caught.message : 'Could not load approvals.',
      )
    } finally {
      setLoading(false)
    }
  }, [status, page])

  useEffect(() => {
    void load()
  }, [load])

  /**
   * Who may decide: the assigned reviewer, or an admin as fallback. This
   * hides buttons only — the server enforces the same rule, and returns 404
   * rather than 403 to anyone else.
   */
  function mayDecide(approval: ApprovalResponse): boolean {
    if (approval.status !== 'PENDING') return false
    return approval.assignedToId === user?.id || user?.role === 'ADMIN'
  }

  return (
    <section>
      <div className="page-head">
        <div>
          <h1>Approvals</h1>
          <p className="page-sub">
            {user?.role === 'EMPLOYEE'
              ? 'Reviews you have requested.'
              : 'Reviews assigned to you, and the ones you have requested.'}
          </p>
        </div>
      </div>

      <div className="filter-bar">
        <label className="sr-only" htmlFor="statusFilter">
          Filter by status
        </label>
        <select
          id="statusFilter"
          value={status}
          onChange={(event) => {
            setStatus(event.target.value as ApprovalStatus | '')
            setPage(0)
          }}
        >
          <option value="PENDING">Pending</option>
          <option value="APPROVED">Approved</option>
          <option value="REJECTED">Rejected</option>
          <option value="">All</option>
        </select>
      </div>

      {error && (
        <p className="alert alert-error" role="alert">
          {error}
        </p>
      )}

      {loading ? (
        <p className="centered-note">Loading…</p>
      ) : approvals.length === 0 ? (
        <p className="centered-note">
          {status === 'PENDING'
            ? 'Nothing is waiting on a decision.'
            : 'Nothing here yet.'}
        </p>
      ) : (
        <table className="data-table">
          <thead>
            <tr>
              <th>Document</th>
              <th>Version</th>
              <th>From</th>
              <th>Reviewer</th>
              <th>Status</th>
              <th>Submitted</th>
              <th />
            </tr>
          </thead>
          <tbody>
            {approvals.map((approval) => (
              <tr key={approval.id}>
                <td>
                  <Link
                    to={`/documents/${approval.documentId}`}
                    className="doc-title"
                  >
                    {approval.documentTitle}
                  </Link>
                  {approval.submissionNote && (
                    <span className="doc-desc">{approval.submissionNote}</span>
                  )}
                </td>
                <td className="version-cell">v{approval.versionNumber}</td>
                <td>{approval.requestedByName}</td>
                <td>{approval.assignedToName}</td>
                <td>
                  <span
                    className={`status-badge status-${approval.status.toLowerCase()}`}
                  >
                    {approval.status}
                  </span>
                </td>
                <td className="date-cell">{formatDate(approval.createdAt)}</td>
                <td className="row-actions">
                  {mayDecide(approval) ? (
                    <>
                      <button
                        type="button"
                        className="link-button"
                        onClick={() =>
                          setDeciding({ approval, decision: 'approve' })
                        }
                      >
                        Approve
                      </button>
                      <button
                        type="button"
                        className="link-button link-danger"
                        onClick={() =>
                          setDeciding({ approval, decision: 'reject' })
                        }
                      >
                        Reject
                      </button>
                    </>
                  ) : (
                    <Link
                      to={`/documents/${approval.documentId}`}
                      className="link-button"
                    >
                      Open
                    </Link>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}

      {totalPages > 1 && (
        <div className="pagination">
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

      {deciding && (
        <DecisionDialog
          approval={deciding.approval}
          decision={deciding.decision}
          onClose={() => setDeciding(null)}
          onDecided={() => {
            setDeciding(null)
            void load()
          }}
        />
      )}
    </section>
  )
}

function formatDate(value: string): string {
  return new Date(value).toLocaleDateString(undefined, {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
  })
}
