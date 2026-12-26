import { useState } from 'react'

import { ApiError } from '../../services/apiClient'
import { documentService } from '../../services/documentService'

interface Props {
  documentId: number
  nextVersion: number
  onClose: () => void
  onAdded: () => void
}

export function NewVersionDialog({
  documentId,
  nextVersion,
  onClose,
  onAdded,
}: Props) {
  const [changeNote, setChangeNote] = useState('')
  const [file, setFile] = useState<File | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    if (!file) return

    setError(null)
    setSubmitting(true)
    try {
      await documentService.addVersion(documentId, changeNote, file)
      onAdded()
    } catch (caught) {
      // 409 means the document is no longer editable -- submitted or approved
      // since this dialog opened. The server's message explains which.
      setError(caught instanceof ApiError ? caught.message : 'The upload failed.')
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
        <h2>New version</h2>
        <p className="modal-sub">
          This will be saved as version {nextVersion}. Earlier versions stay
          readable.
        </p>

        {error && (
          <p className="alert alert-error" role="alert">
            {error}
          </p>
        )}

        <label htmlFor="changeNote">What changed? (optional)</label>
        <textarea
          id="changeNote"
          rows={3}
          maxLength={1000}
          placeholder="Corrected the figures in section 3"
          value={changeNote}
          onChange={(event) => setChangeNote(event.target.value)}
        />

        <label htmlFor="versionFile">File</label>
        <input
          id="versionFile"
          type="file"
          required
          onChange={(event) => setFile(event.target.files?.[0] ?? null)}
        />

        <div className="modal-actions">
          <button type="button" className="link-button" onClick={onClose}>
            Cancel
          </button>
          <button
            type="submit"
            className="primary-button"
            disabled={submitting || !file}
          >
            {submitting ? 'Uploading…' : 'Add version'}
          </button>
        </div>
      </form>
    </div>
  )
}
