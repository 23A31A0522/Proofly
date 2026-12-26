package com.proofly.service;

import com.proofly.dto.response.NotificationResponse;
import com.proofly.entity.Notification;
import com.proofly.entity.NotificationType;
import com.proofly.entity.User;
import com.proofly.repository.NotificationRepository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;

    public NotificationService(NotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
    }

    /**
     * Raises a notification.
     *
     * {@code REQUIRED} on purpose, so this joins the caller's transaction: if
     * the approval that triggered it rolls back, the notification goes with it
     * rather than telling someone about something that never happened. This is
     * the opposite choice from {@code AuditService.recordIndependently}, where
     * the event must survive a failed request.
     *
     * Self-notification is skipped. An admin deciding on their own request
     * does not need telling what they just did.
     */
    /** The message column. Callers may build text from free-form comments. */
    private static final int MAX_MESSAGE = 500;

    @Transactional(propagation = Propagation.REQUIRED)
    public void notify(User recipient, User actor, NotificationType type,
                       String message, String entityType, Long entityId) {

        if (recipient == null) {
            return;
        }
        if (actor != null && recipient.getId().equals(actor.getId())) {
            return;
        }

        Notification notification = new Notification();
        notification.setRecipient(recipient);
        notification.setType(type);
        // A rejection comment may be up to 1000 characters and callers fold
        // it into the message, so this must be truncated here rather than
        // trusted -- otherwise the insert fails and takes the whole approval
        // down with it.
        notification.setMessage(truncate(message));
        notification.setEntityType(entityType);
        notification.setEntityId(entityId);
        notificationRepository.save(notification);
    }

    private static String truncate(String message) {
        if (message == null) {
            return "";
        }
        return message.length() <= MAX_MESSAGE
                ? message
                : message.substring(0, MAX_MESSAGE - 1) + "\u2026";
    }

    @Transactional(readOnly = true)
    public Page<NotificationResponse> list(User user, boolean unreadOnly,
                                           Pageable pageable) {
        Page<Notification> page = unreadOnly
                ? notificationRepository
                      .findByRecipientIdAndReadAtIsNullOrderByCreatedAtDesc(
                              user.getId(), pageable)
                : notificationRepository
                      .findByRecipientIdOrderByCreatedAtDesc(user.getId(), pageable);

        return page.map(NotificationResponse::from);
    }

    @Transactional(readOnly = true)
    public long unreadCount(User user) {
        return notificationRepository.countByRecipientIdAndReadAtIsNull(user.getId());
    }

    /**
     * Marks one notification read. Looked up by id *and* recipient, so another
     * user's id simply does not resolve -- 404, never 403, keeping ids
     * non-enumerable as everywhere else in this codebase.
     */
    @Transactional
    public NotificationResponse markRead(Long id, User user) {
        Notification notification = notificationRepository
                .findByIdAndRecipientId(id, user.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Notification not found: " + id));

        // Keep the original timestamp if it was already read; re-reading is
        // not a new event.
        if (notification.getReadAt() == null) {
            notification.setReadAt(LocalDateTime.now());
            notificationRepository.save(notification);
        }

        return NotificationResponse.from(notification);
    }

    @Transactional
    public int markAllRead(User user) {
        return notificationRepository.markAllRead(user.getId(), LocalDateTime.now());
    }
}
