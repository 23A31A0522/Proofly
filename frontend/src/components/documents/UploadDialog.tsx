import { useState } from 'react'

import { ApiError } from '../../services/apiClient'
import { documentService } from '../../services/documentService'

interface Props {
  onClose: () => void
  onUploaded: () => void
}

export function UploadDialog({ onClose, onUploaded }: Props) {
  const [title, setTitle] = useState('')
  const [description, setDescription] = useState('')
  const [file, setFile] = useState<File | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    if (!file) return

    setError(null)
    setSubmitting(true)
    try {
      await documentService.upload(title, description, file)
      onUploaded()
    } catch (caught) {
      // 415 for a rejected file type and 413 for an oversized one both arrive
      // with a message worth showing verbatim -- the server lists what it allows.
      setError(
        caught instanceof ApiError ? caught.message : 'The upload failed.',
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
        <h2>Upload a document</h2>

        {error && (
          <p className="alert alert-error" role="alert">
            {error}
          </p>
        )}

        <label htmlFor="title">Title</label>
        <input
          id="title"
          required
          maxLength={200}
          value={title}
          onChange={(event) => setTitle(event.target.value)}
        />

        <label htmlFor="description">Description (optional)</label>
        <textarea
          id="description"
          rows={3}
          maxLength={1000}
          value={description}
          onChange={(event) => setDescription(event.target.value)}
        />

        <label htmlFor="file">File</label>
        <input
          id="file"
          type="file"
          required
          onChange={(event) => setFile(event.target.files?.[0] ?? null)}
        />
        <p className="field-hint">
          Text, PDF, Office and image files up to 10&nbsp;MB. The server decides
          what it accepts.
        </p>

        <div className="modal-actions">
          <button type="button" className="link-button" onClick={onClose}>
            Cancel
          </button>
          <button
            type="submit"
            className="primary-button"
            disabled={submitting || !file}
          >
            {submitting ? 'Uploading…' : 'Upload'}
          </button>
        </div>
      </form>
    </div>
  )
}
