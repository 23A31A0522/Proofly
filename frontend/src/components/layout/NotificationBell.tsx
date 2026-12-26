import { useCallback, useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'

import { notificationService } from '../../services/notificationService'
import type { NotificationResponse } from '../../services/types'

/**
 * How often the badge re-checks. Polling rather than a socket: this is one
 * cheap counting query, and a WebSocket would mean session handling and a
 * reconnect strategy for a badge that can be a minute stale without harm.
 */
const POLL_MS = 60_000

export function NotificationBell() {
  const navigate = useNavigate()

  const [count, setCount] = useState(0)
  const [open, setOpen] = useState(false)
  const [items, setItems] = useState<NotificationResponse[]>([])
  const [loading, setLoading] = useState(false)
  const panelRef = useRef<HTMLDivElement>(null)

  const refreshCount = useCallback(async () => {
    try {
      const { count: unread } = await notificationService.unreadCount()
      setCount(unread)
    } catch {
      // A failed poll is not worth interrupting anyone over; the next one
      // will pick it up, and a 401 already logs out via apiClient.
    }
  }, [])

  useEffect(() => {
    void refreshCount()
    const timer = window.setInterval(refreshCount, POLL_MS)
    return () => window.clearInterval(timer)
  }, [refreshCount])

  // Close on an outside click or Escape, as a menu should.
  useEffect(() => {
    if (!open) return

    function onPointerDown(event: MouseEvent) {
      if (!panelRef.current?.contains(event.target as Node)) setOpen(false)
    }
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape') setOpen(false)
    }

    document.addEventListener('mousedown', onPointerDown)
    document.addEventListener('keydown', onKeyDown)
    return () => {
      document.removeEventListener('mousedown', onPointerDown)
      document.removeEventListener('keydown', onKeyDown)
    }
  }, [open])

  async function toggle() {
    const next = !open
    setOpen(next)
    if (!next) return

    setLoading(true)
    try {
      const page = await notificationService.list(false)
      setItems(page.content)
    } catch {
      setItems([])
    } finally {
      setLoading(false)
    }
  }

  async function openNotification(notification: NotificationResponse) {
    setOpen(false)
    if (!notification.read) {
      try {
        await notificationService.markRead(notification.id)
        setCount((current) => Math.max(0, current - 1))
      } catch {
        // Navigating still matters more than the read marker.
      }
    }
    if (notification.entityType === 'Document' && notification.entityId) {
      navigate(`/documents/${notification.entityId}`)
    }
  }

  async function markAllRead() {
    try {
      await notificationService.markAllRead()
      setCount(0)
      setItems((current) => current.map((item) => ({ ...item, read: true })))
    } catch {
      // Leave the badge as it is rather than lying about it.
    }
  }

  return (
    <div className="bell-wrap" ref={panelRef}>
      <button
        type="button"
        className="bell-button"
        onClick={toggle}
        aria-expanded={open}
        aria-haspopup="menu"
        aria-label={
          count > 0 ? `Notifications, ${count} unread` : 'Notifications'
        }
      >
        <BellGlyph />
        {count > 0 && (
          <span className="bell-badge" aria-hidden="true">
            {count > 9 ? '9+' : count}
          </span>
        )}
      </button>

      {open && (
        <div className="bell-panel" role="menu">
          <div className="bell-panel-head">
            <span className="micro">Notifications</span>
            {count > 0 && (
              <button type="button" className="link-button" onClick={markAllRead}>
                Mark all read
              </button>
            )}
          </div>

          {loading ? (
            <p className="bell-empty">Loading…</p>
          ) : items.length === 0 ? (
            <p className="bell-empty">Nothing yet.</p>
          ) : (
            <ul className="bell-list">
              {items.map((notification) => (
                <li key={notification.id}>
                  <button
                    type="button"
                    role="menuitem"
                    className={`bell-item${notification.read ? '' : ' bell-item-unread'}`}
                    onClick={() => openNotification(notification)}
                  >
                    <span className="bell-item-message">
                      {notification.message}
                    </span>
                    <span className="bell-item-when micro">
                      {relativeTime(notification.createdAt)}
                    </span>
                  </button>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </div>
  )
}

/** Drawn rather than imported: no icon dependency for one glyph. */
function BellGlyph() {
  return (
    <svg viewBox="0 0 16 16" width="16" height="16" aria-hidden="true">
      <path
        d="M8 1.75a4 4 0 0 0-4 4v2.6L2.75 11h10.5L12 8.35v-2.6a4 4 0 0 0-4-4Z"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.3"
        strokeLinejoin="round"
      />
      <path
        d="M6.4 13a1.7 1.7 0 0 0 3.2 0"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.3"
        strokeLinecap="round"
      />
    </svg>
  )
}

function relativeTime(value: string): string {
  const seconds = Math.floor((Date.now() - new Date(value).getTime()) / 1000)
  if (seconds < 60) return 'just now'
  if (seconds < 3600) return `${Math.floor(seconds / 60)}m`
  if (seconds < 86_400) return `${Math.floor(seconds / 3600)}h`
  return `${Math.floor(seconds / 86_400)}d`
}
