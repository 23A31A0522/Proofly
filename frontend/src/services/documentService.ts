import { ApiError, api, tokenStore } from './apiClient'
import type {
  DocumentComparisonResponse,
  DocumentResponse,
  DocumentStatus,
  DocumentVersionResponse,
  Page,
} from './types'

export interface DocumentQuery {
  search?: string
  status?: DocumentStatus | ''
  page?: number
  size?: number
}

export const documentService = {
  list: ({ search, status, page = 0, size = 20 }: DocumentQuery = {}) => {
    const params = new URLSearchParams()
    if (search) params.set('search', search)
    if (status) params.set('status', status)
    params.set('page', String(page))
    params.set('size', String(size))

    return api.get<Page<DocumentResponse>>(`/api/documents?${params}`)
  },

  getById: (id: number) => api.get<DocumentResponse>(`/api/documents/${id}`),

  listVersions: (id: number) =>
    api.get<DocumentVersionResponse[]>(`/api/documents/${id}/versions`),

  addVersion: (id: number, changeNote: string, file: File) => {
    const formData = new FormData()
    formData.append('file', file)
    // changeNote is a @RequestParam on the server; as a multipart form field
    // Spring binds it the same way.
    if (changeNote) formData.append('changeNote', changeNote)
    return api.upload<DocumentVersionResponse>(
      `/api/documents/${id}/versions`,
      formData,
    )
  },

  /** Restoring appends a new version. Nothing is rewound or deleted. */
  restoreVersion: (id: number, versionNumber: number, changeNote?: string) => {
    const query = changeNote ? `?changeNote=${encodeURIComponent(changeNote)}` : ''
    return api.post<DocumentVersionResponse>(
      `/api/documents/${id}/versions/${versionNumber}/restore${query}`,
    )
  },

  compare: (id: number, from: number, to: number) =>
    api.get<DocumentComparisonResponse>(
      `/api/documents/${id}/compare?from=${from}&to=${to}`,
    ),

  update: (id: number, title: string, description: string) =>
    api.put<DocumentResponse>(`/api/documents/${id}`, { title, description }),

  archive: (id: number) =>
    api.patch<DocumentResponse>(`/api/documents/${id}/archive`),

  upload: (title: string, description: string, file: File) => {
    const formData = new FormData()
    formData.append('file', file)
    formData.append('title', title)
    if (description) formData.append('description', description)
    return api.upload<DocumentResponse>('/api/documents', formData)
  },

  /**
   * Downloads a version's file.
   *
   * This cannot be a plain link: the endpoint requires the Bearer token, and a
   * browser navigation sends no Authorization header, so the link would simply
   * 401. The bytes are fetched with the header, turned into an object URL, and
   * handed to a synthetic anchor; the filename comes from Content-Disposition,
   * which the backend sets.
   */
  download: async (id: number, versionNumber?: number): Promise<void> => {
    const token = tokenStore.get()
    const query = versionNumber ? `?version=${versionNumber}` : ''

    const response = await fetch(`/api/documents/${id}/download${query}`, {
      headers: token ? { Authorization: `Bearer ${token}` } : {},
    })

    if (!response.ok) {
      throw new ApiError(response.status, 'The file could not be downloaded.')
    }

    const blob = await response.blob()
    const objectUrl = URL.createObjectURL(blob)

    try {
      const anchor = document.createElement('a')
      anchor.href = objectUrl
      anchor.download = filenameFrom(response.headers.get('Content-Disposition'))
      document.body.appendChild(anchor)
      anchor.click()
      anchor.remove()
    } finally {
      // Releases the blob; without this the bytes stay in memory for the
      // lifetime of the page.
      URL.revokeObjectURL(objectUrl)
    }
  },
}

/**
 * Reads the filename the server sent.
 *
 * The backend writes RFC 5987 form: filename*=UTF-8''name.txt
 */
function filenameFrom(header: string | null): string {
  if (!header) return 'download'

  const encoded = /filename\*=UTF-8''([^;]+)/i.exec(header)
  if (encoded) {
    try {
      return decodeURIComponent(encoded[1])
    } catch {
      return encoded[1]
    }
  }

  const plain = /filename="?([^";]+)"?/i.exec(header)
  return plain ? plain[1] : 'download'
}
