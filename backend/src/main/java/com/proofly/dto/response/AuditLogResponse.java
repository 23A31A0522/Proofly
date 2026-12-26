package com.proofly.dto.response;

import com.proofly.entity.AuditAction;
import com.proofly.entity.AuditLog;
import com.proofly.entity.Role;

import java.time.LocalDateTime;

public record AuditLogResponse(
        Long id,
        Long actorId,
        String actorEmail,
        Role actorRole,
        AuditAction action,
        String entityType,
        Long entityId,
        String details,
        String ipAddress,
        LocalDateTime createdAt
) {
    public static AuditLogResponse from(AuditLog log) {
        return new AuditLogResponse(
                log.getId(), log.getActorId(), log.getActorEmail(), log.getActorRole(),
                log.getAction(), log.getEntityType(), log.getEntityId(),
                log.getDetails(), log.getIpAddress(), log.getCreatedAt()
        );
    }
}
