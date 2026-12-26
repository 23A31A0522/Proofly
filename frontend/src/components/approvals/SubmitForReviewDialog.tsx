import { useEffect, useState } from 'react'

import { ApiError } from '../../services/apiClient'
import { approvalService } from '../../services/approvalService'
import type { ReviewerResponse } from '../../services/types'

interface Props {
  documentId: number
  versionNumber: number
  onClose: () => void
  onSubmitted: () => void
}

export function SubmitForReviewDialog({
  documentId,
  versionNumber,
  onClose,
  onSubmitted,
}: Props) {
  const [reviewers, setReviewers] = useState<ReviewerResponse[]>([])
  const [assignedToId, setAssignedToId] = useState('')
  const [note, setNote] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [submitting, setSubmitting] = useState(false)

  useEffect(() => {
    approvalService
      .reviewers()
      .then(setReviewers)
      .catch(() => setError('Could not load the list of reviewers.'))
      .finally(() => setLoading(false))
  }, [])

  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    if (!assignedToId) return

    setError(null)
    setSubmitting(true)
    try {
      await approvalService.submit(documentId, Number(assignedToId), note)
      onSubmitted()
    } catch (caught) {
      // The server refuses self-assignment and a second pending request;
      // its message is more precise than anything written here.
      setError(
        caught instanceof ApiError ? caught.message : 'Could not submit.',
      )
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <form
        className="modal"
        onClick={(event) => event.stopPropagation()}
        onSubmit={handleSubmit}
      >
        <h2>Submit for review</h2>
        <p className="modal-sub">
          Version {versionNumber} will be sent as it stands. While the review is
          open the document is frozen, so the reviewer sees exactly these bytes.
        </p>

        {error && (
          <p className="alert alert-error" role="alert">
            {error}
          </p>
        )}

        <label htmlFor="assignedTo">Reviewer</label>
        {loading ? (
          <p className="field-hint">Loading reviewers…</p>
        ) : reviewers.length === 0 ? (
          <p className="field-hint">
            There are no active managers or admins to review this.
          </p>
        ) : (
          <select
            id="assignedTo"
            required
            value={assignedToId}
            onChange={(event) => setAssignedToId(event.target.value)}
          >
            <option value="">Choose a reviewer…</option>
            {reviewers.map((reviewer) => (
              <option key={reviewer.id} value={reviewer.id}>
                {reviewer.fullName} · {reviewer.role}
              </option>
            ))}
          </select>
        )}

        <label htmlFor="note">Note for the reviewer (optional)</label>
        <textarea
          id="note"
          rows={3}
          maxLength={1000}
          placeholder="Ready for sign-off — section 3 has the corrected figures."
          value={note}
          onChange={(event) => setNote(event.target.value)}
        />

        <div className="modal-actions">
          <button type="button" className="link-button" onClick={onClose}>
            Cancel
          </button>
          <button
            type="submit"
            className="primary-button"
            disabled={submitting || !assignedToId}
          >
            {submitting ? 'Submitting…' : 'Submit'}
          </button>
        </div>
      </form>
    </div>
  )
}
