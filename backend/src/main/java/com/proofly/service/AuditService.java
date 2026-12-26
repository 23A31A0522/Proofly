package com.proofly.service;

import com.proofly.dto.response.AuditLogResponse;
import com.proofly.entity.AuditAction;
import com.proofly.entity.Role;
import com.proofly.entity.AuditLog;
import com.proofly.entity.User;
import com.proofly.repository.AuditLogRepository;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;

@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    public AuditService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    /**
     * Records an event as part of the caller's transaction.
     *
     * Joining the transaction is deliberate: if the action being recorded
     * rolls back, its audit row must roll back with it, or the trail would
     * claim something happened that did not.
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public void record(AuditAction action, String entityType, Long entityId,
                       String details, User actor) {

        auditLogRepository.save(new AuditLog(
                actor == null ? null : actor.getId(),
                actor == null ? null : actor.getEmail(),
                actor == null ? null : actor.getRole(),
                action, entityType, entityId, truncate(details), currentIpAddress()));
    }

    /**
     * Records an event in its own transaction, so it survives even when the
     * surrounding request fails.
     *
     * This is what a failed login needs: the request ends in a 401, and a
     * record that joined that outcome would be lost — which is precisely the
     * event a security trail must not lose.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordIndependently(AuditAction action, Long actorId, String actorEmail,
                                    Role actorRole, String entityType, Long entityId,
                                    String details) {

        // actorRole is null only when there is genuinely no account behind the
        // event -- a sign-in attempt for an address that does not exist. Any
        // other null here would be the trail quietly losing half of the actor
        // snapshot it exists to keep.
        auditLogRepository.save(new AuditLog(
                actorId, actorEmail, actorRole, action, entityType, entityId,
                truncate(details), currentIpAddress()));
    }

    @Transactional(readOnly = true)
    public Page<AuditLogResponse> search(AuditAction action, Long actorId,
                                        String entityType, Long entityId,
                                        LocalDateTime from, LocalDateTime to,
                                        Pageable pageable) {

        return auditLogRepository
                .search(action, actorId, entityType, entityId, from, to, pageable)
                .map(AuditLogResponse::from);
    }

    /** The details column's width. */
    private static final int MAX_DETAILS = 1000;

    /**
     * Callers fold free-form text into details -- a rejection's comments, for
     * one, which may themselves be 1000 characters. Without this a maximum
     * length comment overflows the column and the insert takes the whole
     * action down with it: the audit trail must never be what breaks the
     * thing it is recording.
     */
    private static String truncate(String details) {
        if (details == null || details.length() <= MAX_DETAILS) {
            return details;
        }
        return details.substring(0, MAX_DETAILS - 1) + "\u2026";
    }

    /**
     * The caller's address, or null outside a web request (a scheduled job or
     * the admin bootstrap, for instance).
     *
     * Behind a reverse proxy this is the proxy's address until Boot is
     * configured to honour forwarded headers
     * (server.forward-headers-strategy), so do not treat it as the client's
     * true address in production without that.
     */
    private static String currentIpAddress() {
        if (RequestContextHolder.getRequestAttributes()
                instanceof ServletRequestAttributes attributes) {
            HttpServletRequest request = attributes.getRequest();
            return request.getRemoteAddr();
        }
        return null;
    }
}
