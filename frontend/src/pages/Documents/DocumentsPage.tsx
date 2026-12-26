import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'

import { useAuth } from '../../hooks/useAuth'
import { ApiError } from '../../services/apiClient'
import { documentService } from '../../services/documentService'
import type { DocumentResponse, DocumentStatus, Page } from '../../services/types'
import { UploadDialog } from '../../components/documents/UploadDialog'

const STATUSES: DocumentStatus[] = [
  'DRAFT',
  'PENDING_APPROVAL',
  'APPROVED',
  'REJECTED',
  'ARCHIVED',
]

export function DocumentsPage() {
  const { user } = useAuth()

  const [page, setPage] = useState<Page<DocumentResponse> | null>(null)
  const [pageNumber, setPageNumber] = useState(0)
  const [search, setSearch] = useState('')
  const [status, setStatus] = useState<DocumentStatus | ''>('')
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [uploadOpen, setUploadOpen] = useState(false)

  const load = useCallback(async () => {
    setLoading(true)
    setError(null)
    try {
      setPage(await documentService.list({ search, status, page: pageNumber }))
    } catch (caught) {
      setError(
        caught instanceof ApiError
          ? caught.message
          : 'Could not load documents. Is the backend running?',
      )
    } finally {
      setLoading(false)
    }
  }, [search, status, pageNumber])

  // Typing in the search box should not fire a request per keystroke.
  useEffect(() => {
    const timer = setTimeout(load, 250)
    return () => clearTimeout(timer)
  }, [load])

  async function handleDownload(document: DocumentResponse) {
    try {
      await documentService.download(document.id)
    } catch {
      setError(`Could not download "${document.title}".`)
    }
  }

  return (
    <section>
      <div className="page-head">
        <div>
          <h1>Documents</h1>
          <p className="page-sub">
            {user?.role === 'EMPLOYEE'
              ? 'Documents you own.'
              : 'All documents you can review.'}
          </p>
        </div>
        <button
          type="button"
          className="primary-button"
          onClick={() => setUploadOpen(true)}
        >
          Upload
        </button>
      </div>

      <div className="filters">
        <input
          type="search"
          placeholder="Search by title…"
          value={search}
          onChange={(event) => {
            setSearch(event.target.value)
            setPageNumber(0)
          }}
        />
        <select
          value={status}
          onChange={(event) => {
            setStatus(event.target.value as DocumentStatus | '')
            setPageNumber(0)
          }}
        >
          <option value="">Any status</option>
          {STATUSES.map((value) => (
            <option key={value} value={value}>
              {value.replace('_', ' ')}
            </option>
          ))}
        </select>
      </div>

      {error && (
        <p className="alert alert-error" role="alert">
          {error}
        </p>
      )}

      {loading && !page ? (
        <p className="centered-note">Loading…</p>
      ) : page && page.content.length === 0 ? (
        <p className="empty-note">
          {search || status
            ? 'No documents match these filters.'
            : 'No documents yet. Upload one to get started.'}
        </p>
      ) : (
        <table className="data-table">
          <thead>
            <tr>
              <th>Title</th>
              <th>Status</th>
              <th>Version</th>
              <th>Owner</th>
              <th>Updated</th>
              <th />
            </tr>
          </thead>
          <tbody>
            {page?.content.map((document) => (
              <tr key={document.id}>
                <td>
                  <Link to={`/documents/${document.id}`} className="doc-title">
                    {document.title}
                  </Link>
                  {document.description && (
                    <span className="doc-desc">{document.description}</span>
                  )}
                </td>
                <td>
                  <span className={`status-badge status-${document.status.toLowerCase()}`}>
                    {document.status.replace('_', ' ')}
                  </span>
                </td>
                <td className="version-cell">v{document.currentVersionNo}</td>
                <td>{document.ownerName}</td>
                <td className="date-cell">
                  {formatDate(document.updatedAt ?? document.createdAt)}
                </td>
                <td>
                  <button
                    type="button"
                    className="link-button"
                    onClick={() => handleDownload(document)}
                  >
                    Download
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}

      {page && page.totalPages > 1 && (
        <div className="pager">
          <button
            type="button"
            disabled={page.first}
            onClick={() => setPageNumber((current) => current - 1)}
          >
            Previous
          </button>
          <span>
            Page {page.number + 1} of {page.totalPages}
          </span>
          <button
            type="button"
            disabled={page.last}
            onClick={() => setPageNumber((current) => current + 1)}
          >
            Next
          </button>
        </div>
      )}

      {uploadOpen && (
        <UploadDialog
          onClose={() => setUploadOpen(false)}
          onUploaded={() => {
            setUploadOpen(false)
            void load()
          }}
        />
      )}
    </section>
  )
}

function formatDate(value: string): string {
  // Compact by design: the table is scanned, not read.
  return new Date(value).toLocaleDateString(undefined, {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
  })
}
