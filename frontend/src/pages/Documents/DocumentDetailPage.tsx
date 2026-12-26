import { useCallback, useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'

import { DiffView } from '../../components/documents/DiffView'
import { SubmitForReviewDialog } from '../../components/approvals/SubmitForReviewDialog'
import { NewVersionDialog } from '../../components/documents/NewVersionDialog'
import { useAuth } from '../../hooks/useAuth'
import { ApiError } from '../../services/apiClient'
import { approvalService } from '../../services/approvalService'
import { documentService } from '../../services/documentService'
import type {
  ApprovalResponse,
  DocumentComparisonResponse,
  DocumentResponse,
  DocumentVersionResponse,
} from '../../services/types'

/** Content may only change while the document is in one of these states. */
const EDITABLE: DocumentResponse['status'][] = ['DRAFT', 'REJECTED']

export function DocumentDetailPage() {
  const { id } = useParams<{ id: string }>()
  const documentId = Number(id)
  const { user } = useAuth()

  const [document, setDocument] = useState<DocumentResponse | null>(null)
  const [versions, setVersions] = useState<DocumentVersionResponse[]>([])
  const [comparison, setComparison] = useState<DocumentComparisonResponse | null>(
    null,
  )
  const [compareFrom, setCompareFrom] = useState<number | null>(null)
  const [compareTo, setCompareTo] = useState<number | null>(null)

  const [loading, setLoading] = useState(true)
  const [comparing, setComparing] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [newVersionOpen, setNewVersionOpen] = useState(false)
  const [submitOpen, setSubmitOpen] = useState(false)
  const [approvals, setApprovals] = useState<ApprovalResponse[]>([])

  const load = useCallback(async () => {
    setLoading(true)
    setError(null)
    try {
      const [loadedDocument, loadedVersions, loadedApprovals] =
        await Promise.all([
          documentService.getById(documentId),
          documentService.listVersions(documentId),
          approvalService.historyFor(documentId),
        ])

      setDocument(loadedDocument)
      setVersions(loadedVersions)
      setApprovals(loadedApprovals)

      // Default to the most useful comparison: what changed last.
      if (loadedVersions.length > 1) {
        const current = loadedVersions[0].versionNumber
        setCompareFrom(current - 1)
        setCompareTo(current)
      }
    } catch (caught) {
      // A document the user may not see returns 404, not 403, by design --
      // ids are not meant to be enumerable.
      setError(
        caught instanceof ApiError
          ? caught.status === 404
            ? 'This document does not exist, or you do not have access to it.'
            : caught.message
          : 'Could not load this document.',
      )
    } finally {
      setLoading(false)
    }
  }, [documentId])

  useEffect(() => {
    void load()
  }, [load])

  async function runComparison() {
    if (compareFrom === null || compareTo === null) return

    setComparing(true)
    setError(null)
    try {
      setComparison(await documentService.compare(documentId, compareFrom, compareTo))
    } catch (caught) {
      setError(
        caught instanceof ApiError ? caught.message : 'Could not compare versions.',
      )
    } finally {
      setComparing(false)
    }
  }

  async function handleRestore(versionNumber: number) {
    setBusy(true)
    setError(null)
    try {
      await documentService.restoreVersion(documentId, versionNumber)
      setComparison(null)
      await load()
    } catch (caught) {
      setError(
        caught instanceof ApiError ? caught.message : 'Could not restore.',
      )
    } finally {
      setBusy(false)
    }
  }

  async function handleDownload(versionNumber?: number) {
    try {
      await documentService.download(documentId, versionNumber)
    } catch {
      setError('Could not download that version.')
    }
  }

  async function handleArchive() {
    setBusy(true)
    setError(null)
    try {
      await documentService.archive(documentId)
      await load()
    } catch (caught) {
      setError(caught instanceof ApiError ? caught.message : 'Could not archive.')
    } finally {
      setBusy(false)
    }
  }

  if (loading) {
    return <p className="centered-note">Loading…</p>
  }

  if (!document) {
    return (
      <div className="centered-note">
        <p>{error}</p>
        <Link to="/documents" className="link-button">
          Back to documents
        </Link>
      </div>
    )
  }

  const isOwner = document.ownerId === user?.id
  const mayEdit = (isOwner || user?.role === 'ADMIN') && EDITABLE.includes(document.status)

  return (
    <section>
      <Link to="/documents" className="back-link">
        ← Documents
      </Link>

      <div className="page-head">
        <div>
          <h1>{document.title}</h1>
          {document.description && (
            <p className="page-sub">{document.description}</p>
          )}
          <div className="meta-row">
            <span className={`status-badge status-${document.status.toLowerCase()}`}>
              {document.status.replace('_', ' ')}
            </span>
            <span className="micro">{document.ownerName}</span>
            <span className="micro">
              {versions.length} version{versions.length === 1 ? '' : 's'}
            </span>
          </div>
        </div>

        <div className="head-actions">
          <button
            type="button"
            className="ghost-button"
            onClick={() => handleDownload()}
          >
            Download current
          </button>
          {mayEdit && (
            <>
              <button
                type="button"
                className="ghost-button"
                onClick={() => setNewVersionOpen(true)}
              >
                New version
              </button>
              <button
                type="button"
                className="primary-button"
                onClick={() => setSubmitOpen(true)}
              >
                Submit for review
              </button>
            </>
          )}
        </div>
      </div>

      {error && (
        <p className="alert alert-error" role="alert">
          {error}
        </p>
      )}

      {!mayEdit && (isOwner || user?.role === 'ADMIN') && (
        <p className="notice">
          This document is {document.status.replace('_', ' ').toLowerCase()}, so
          its content is frozen. Only a draft or a rejected document accepts new
          versions.
        </p>
      )}

      {/* ---------------- version history ---------------- */}

      <h2 className="section-head">History</h2>

      <table className="data-table">
        <thead>
          <tr>
            <th>Version</th>
            <th>What changed</th>
            <th>By</th>
            <th>Size</th>
            <th>When</th>
            <th />
          </tr>
        </thead>
        <tbody>
          {versions.map((version) => (
            <tr key={version.id}>
              <td className="version-cell">
                v{version.versionNumber}
                {version.versionNumber === document.currentVersionNo && (
                  <span className="current-tag">current</span>
                )}
              </td>
              <td>
                <span className="change-note">{version.changeNote ?? '—'}</span>
                <span className="doc-desc">{version.originalFilename}</span>
              </td>
              <td>{version.createdByName}</td>
              <td className="version-cell">{formatBytes(version.fileSize)}</td>
              <td className="date-cell">{formatDate(version.createdAt)}</td>
              <td className="row-actions">
                <button
                  type="button"
                  className="link-button"
                  onClick={() => handleDownload(version.versionNumber)}
                >
                  Download
                </button>
                {mayEdit && version.versionNumber !== document.currentVersionNo && (
                  <button
                    type="button"
                    className="link-button"
                    disabled={busy}
                    onClick={() => handleRestore(version.versionNumber)}
                    // A title attribute would become the button's accessible
                    // name, so a screen reader would announce the sentence
                    // instead of "Restore". Described by, not labelled by.
                    aria-describedby="restore-help"
                  >
                    Restore
                  </button>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>

      {mayEdit && versions.length > 1 && (
        <p className="field-hint" id="restore-help">
          Restoring saves that version's content as a new version. Nothing is
          deleted or rewound.
        </p>
      )}

      {/* ---------------- comparison ---------------- */}

      {versions.length > 1 && (
        <>
          <h2 className="section-head">Compare</h2>

          <div className="compare-bar">
            <label className="sr-only" htmlFor="compareFrom">
              Compare from version
            </label>
            <select
              id="compareFrom"
              value={compareFrom ?? ''}
              onChange={(event) => setCompareFrom(Number(event.target.value))}
            >
              {versions.map((version) => (
                <option key={version.id} value={version.versionNumber}>
                  v{version.versionNumber}
                </option>
              ))}
            </select>

            <span className="compare-arrow" aria-hidden="true">
              →
            </span>

            <label className="sr-only" htmlFor="compareTo">
              Compare to version
            </label>
            <select
              id="compareTo"
              value={compareTo ?? ''}
              onChange={(event) => setCompareTo(Number(event.target.value))}
            >
              {versions.map((version) => (
                <option key={version.id} value={version.versionNumber}>
                  v{version.versionNumber}
                </option>
              ))}
            </select>

            <button
              type="button"
              className="ghost-button"
              disabled={comparing}
              onClick={runComparison}
            >
              {comparing ? 'Comparing…' : 'Compare'}
            </button>
          </div>

          {comparison && <DiffView comparison={comparison} />}
        </>
      )}

      {/* ---------------- approval history ---------------- */}

      {approvals.length > 0 && (
        <>
          <h2 className="section-head">Review history</h2>
          <ul className="approval-list">
            {approvals.map((approval) => (
              <li key={approval.id} className="approval-entry">
                <div className="approval-entry-head">
                  <span
                    className={`status-badge status-${approval.status.toLowerCase()}`}
                  >
                    {approval.status}
                  </span>
                  <span className="micro">v{approval.versionNumber}</span>
                  <span className="micro">
                    {approval.requestedByName} → {approval.assignedToName}
                  </span>
                  <span className="micro approval-date">
                    {formatDate(approval.decidedAt ?? approval.createdAt)}
                  </span>
                </div>
                {approval.submissionNote && (
                  <p className="approval-note">{approval.submissionNote}</p>
                )}
                {approval.decisionComments && (
                  <p className="approval-note approval-decision">
                    {approval.decisionComments}
                  </p>
                )}
              </li>
            ))}
          </ul>
        </>
      )}

      {/* ---------------- archive ---------------- */}

      {(isOwner || user?.role === 'ADMIN') && document.status !== 'ARCHIVED' && (
        <div className="danger-zone">
          <div>
            <p className="danger-title">Archive this document</p>
            <p className="field-hint">
              Archiving replaces deletion. The document, its versions and its
              files all stay readable.
            </p>
          </div>
          <button
            type="button"
            className="ghost-button"
            disabled={busy}
            onClick={handleArchive}
          >
            Archive
          </button>
        </div>
      )}

      {submitOpen && document && (
        <SubmitForReviewDialog
          documentId={documentId}
          versionNumber={document.currentVersionNo}
          onClose={() => setSubmitOpen(false)}
          onSubmitted={() => {
            setSubmitOpen(false)
            void load()
          }}
        />
      )}

      {newVersionOpen && (
        <NewVersionDialog
          documentId={documentId}
          nextVersion={document.currentVersionNo + 1}
          onClose={() => setNewVersionOpen(false)}
          onAdded={() => {
            setNewVersionOpen(false)
            setComparison(null)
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

function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}
