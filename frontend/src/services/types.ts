/**
 * Types mirroring the backend's response records.
 *
 * Kept in one place so a change to an API shape surfaces as a compile error
 * at every call site rather than as undefined at runtime.
 */

export type Role = 'ADMIN' | 'MANAGER' | 'EMPLOYEE'

export type DocumentStatus =
  | 'DRAFT'
  | 'PENDING_APPROVAL'
  | 'APPROVED'
  | 'REJECTED'
  | 'ARCHIVED'

export interface LoginResponse {
  accessToken: string
  tokenType: string
  expiresIn: number
  email: string
  role: Role
}

export interface UserResponse {
  id: number
  fullName: string
  email: string
  role: Role
  active: boolean
  createdAt: string
  updatedAt: string | null
}

export interface DocumentResponse {
  id: number
  title: string
  description: string | null
  status: DocumentStatus
  currentVersionNo: number
  ownerId: number
  ownerName: string
  createdAt: string
  updatedAt: string | null
}

/** Spring Data's Page, narrowed to the fields the UI actually uses. */
export interface Page<T> {
  content: T[]
  totalElements: number
  totalPages: number
  number: number
  size: number
  first: boolean
  last: boolean
}

export interface DocumentVersionResponse {
  id: number
  versionNumber: number
  originalFilename: string
  contentType: string
  fileSize: number
  checksumSha256: string
  changeNote: string | null
  createdById: number
  createdByName: string
  createdAt: string
}

export type DiffType = 'UNCHANGED' | 'ADDED' | 'REMOVED'

export interface DiffLine {
  type: DiffType
  /** Line number in the older version; null for an added line. */
  fromLine: number | null
  /** Line number in the newer version; null for a removed line. */
  toLine: number | null
  text: string
}

export interface VersionSummary {
  versionNumber: number
  originalFilename: string
  contentType: string
  fileSize: number
  checksumSha256: string
  createdAt: string
}

/**
 * Three booleans, because three different things can be true: the bytes match,
 * the content is text at all, and the diff actually ran. When `completed` is
 * false, `note` says why -- an empty `lines` array must never be read as
 * "no changes".
 */
export interface DocumentComparisonResponse {
  documentId: number
  from: VersionSummary
  to: VersionSummary
  identical: boolean
  comparable: boolean
  completed: boolean
  note: string | null
  linesAdded: number
  linesRemoved: number
  lines: DiffLine[]
}

export type ApprovalStatus = 'PENDING' | 'APPROVED' | 'REJECTED'

export interface ReviewerResponse {
  id: number
  fullName: string
  role: Role
}

/**
 * An approval points at the exact version submitted, not just the document,
 * so a decision is always traceable to the bytes the reviewer saw.
 */
export interface ApprovalResponse {
  id: number
  documentId: number
  documentTitle: string
  versionId: number
  versionNumber: number
  status: ApprovalStatus
  requestedById: number
  requestedByName: string
  assignedToId: number
  assignedToName: string
  submissionNote: string | null
  decisionComments: string | null
  decidedAt: string | null
  createdAt: string
}

export type NotificationType =
  | 'APPROVAL_REQUESTED'
  | 'APPROVAL_GRANTED'
  | 'APPROVAL_REJECTED'

export interface NotificationResponse {
  id: number
  type: NotificationType
  message: string
  entityType: string | null
  entityId: number | null
  read: boolean
  readAt: string | null
  createdAt: string
}
