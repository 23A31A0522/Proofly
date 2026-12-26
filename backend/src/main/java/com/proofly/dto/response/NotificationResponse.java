package com.proofly.dto.response;

import com.proofly.entity.Notification;
import com.proofly.entity.NotificationType;

import java.time.LocalDateTime;

/** The recipient is never included: you only ever read your own. */
public record NotificationResponse(
        Long id,
        NotificationType type,
        String message,
        String entityType,
        Long entityId,
        boolean read,
        LocalDateTime readAt,
        LocalDateTime createdAt
) {
    public static NotificationResponse from(Notification notification) {
        return new NotificationResponse(
                notification.getId(),
                notification.getType(),
                notification.getMessage(),
                notification.getEntityType(),
                notification.getEntityId(),
                notification.getReadAt() != null,
                notification.getReadAt(),
                notification.getCreatedAt()
        );
    }
}
