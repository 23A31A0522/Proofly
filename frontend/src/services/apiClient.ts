import type { Page } from './types'

const TOKEN_KEY = 'proofly.accessToken'

/**
 * A failed request, normalised.
 *
 * The backend answers errors in two shapes: a plain message for 401/403/404/409,
 * and a fieldErrors map for validation failures. Both arrive here as one type so
 * callers do not have to guess which they received.
 */
export class ApiError extends Error {
  // Declared explicitly rather than as constructor parameter properties, which
  // the project's erasableSyntaxOnly setting disallows: that option permits
  // only TypeScript syntax that can be stripped without emitting extra code.
  readonly status: number
  readonly fieldErrors?: Record<string, string>

  constructor(
    status: number,
    message: string,
    fieldErrors?: Record<string, string>,
  ) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.fieldErrors = fieldErrors
  }
}

/**
 * The token lives in localStorage, which means it survives a page reload but is
 * readable by any script running on the page. That is the usual trade for a
 * stateless JWT in a single-page app; the alternative that actually closes the
 * hole is an httpOnly cookie, which needs CSRF handling on the server.
 */
export const tokenStore = {
  get: () => localStorage.getItem(TOKEN_KEY),
  set: (token: string) => localStorage.setItem(TOKEN_KEY, token),
  clear: () => localStorage.removeItem(TOKEN_KEY),
}

/** Listeners notified when the server rejects our token, so the app can log out. */
const unauthorizedHandlers = new Set<() => void>()

export function onUnauthorized(handler: () => void): () => void {
  unauthorizedHandlers.add(handler)
  return () => unauthorizedHandlers.delete(handler)
}

interface RequestOptions {
  method?: string
  body?: unknown
  /** Set for endpoints that may legitimately 401, such as login itself. */
  skipAuthRedirect?: boolean
}

async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const { method = 'GET', body, skipAuthRedirect = false } = options

  const headers: Record<string, string> = {}
  const token = tokenStore.get()
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }

  const response = await fetch(path, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  })

  if (response.status === 401 && !skipAuthRedirect) {
    // The token is absent, expired, or belongs to a deactivated account.
    // Whichever it is, this session is over.
    unauthorizedHandlers.forEach((handler) => handler())
  }

  if (response.status === 204) {
    return undefined as T
  }

  const text = await response.text()
  const payload: unknown = text ? safeParse(text) : null

  if (!response.ok) {
    throw toApiError(response.status, payload)
  }

  return payload as T
}

function safeParse(text: string): unknown {
  try {
    return JSON.parse(text)
  } catch {
    // A proxy or container error page is not JSON; keep it as a message.
    return { message: text }
  }
}

function toApiError(status: number, payload: unknown): ApiError {
  const body = (payload ?? {}) as {
    message?: string
    error?: string
    fieldErrors?: Record<string, string>
  }

  const message =
    body.message ??
    body.error ??
    (status === 401
      ? 'Your session has expired. Please sign in again.'
      : 'Something went wrong. Please try again.')

  return new ApiError(status, message, body.fieldErrors)
}

export const api = {
  get: <T>(path: string) => request<T>(path),
  post: <T>(path: string, body?: unknown, options?: RequestOptions) =>
    request<T>(path, { ...options, method: 'POST', body }),
  put: <T>(path: string, body?: unknown) => request<T>(path, { method: 'PUT', body }),
  patch: <T>(path: string, body?: unknown) =>
    request<T>(path, { method: 'PATCH', body }),

  /**
   * Multipart upload. The Content-Type header is deliberately not set: the
   * browser has to add it itself so it can include the multipart boundary.
   */
  upload: async <T>(path: string, formData: FormData): Promise<T> => {
    const token = tokenStore.get()
    const response = await fetch(path, {
      method: 'POST',
      headers: token ? { Authorization: `Bearer ${token}` } : {},
      body: formData,
    })

    if (response.status === 401) {
      unauthorizedHandlers.forEach((handler) => handler())
    }

    const text = await response.text()
    const payload: unknown = text ? safeParse(text) : null

    if (!response.ok) {
      throw toApiError(response.status, payload)
    }
    return payload as T
  },
}

export type { Page }
