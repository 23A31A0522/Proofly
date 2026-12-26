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
