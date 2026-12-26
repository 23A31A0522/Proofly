import { useState } from 'react'

import { ApiError } from '../../services/apiClient'
import { approvalService } from '../../services/approvalService'
import type { ApprovalResponse } from '../../services/types'

interface Props {
  approval: ApprovalResponse
  decision: 'approve' | 'reject'
  onClose: () => void
  onDecided: () => void
}

export function DecisionDialog({
  approval,
  decision,
  onClose,
  onDecided,
}: Props) {
  const [comments, setComments] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  const rejecting = decision === 'reject'

  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    // The server requires comments on a rejection. Enforced here too, so the
    // reviewer is told before the request rather than after it.
    if (rejecting && !comments.trim()) {
      setError('A rejection has to say why, so the owner knows what to fix.')
      return
    }

    setError(null)
    setSubmitting(true)
    try {
      if (rejecting) {
        await approvalService.reject(approval.id, comments.trim())
      } else {
        await approvalService.approve(approval.id, comments.trim())
      }
      onDecided()
    } catch (caught) {
      setError(
        caught instanceof ApiError
          ? caught.message
          : 'Could not record the decision.',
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
        <h2>{rejecting ? 'Reject' : 'Approve'}</h2>
        <p className="modal-sub">
          {approval.documentTitle} · version {approval.versionNumber}, submitted
          by {approval.requestedByName}.
          {rejecting
            ? ' The owner will be able to edit and resubmit.'
            : ' The document stays frozen once approved.'}
        </p>

        {error && (
          <p className="alert alert-error" role="alert">
            {error}
          </p>
        )}

        <label htmlFor="comments">
          {rejecting ? 'What needs changing?' : 'Comments (optional)'}
        </label>
        <textarea
          id="comments"
          rows={4}
          maxLength={1000}
          required={rejecting}
          autoFocus
          placeholder={
            rejecting
              ? 'The figures in section 3 do not match the appendix.'
              : 'Looks right to me.'
          }
          value={comments}
          onChange={(event) => setComments(event.target.value)}
        />

        <div className="modal-actions">
          <button type="button" className="link-button" onClick={onClose}>
            Cancel
          </button>
          <button
            type="submit"
            className={rejecting ? 'danger-button' : 'primary-button'}
            disabled={submitting}
          >
            {submitting
              ? 'Saving…'
              : rejecting
                ? 'Reject'
                : 'Approve'}
          </button>
        </div>
      </form>
    </div>
  )
}
