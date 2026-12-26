package com.proofly.repository;

import com.proofly.entity.Notification;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Every method is scoped by recipient. There is deliberately no "find by id"
 * that ignores the owner -- a notification is personal, and not even an admin
 * reads someone else's.
 */
public interface NotificationRepository extends JpaRepository<Notification, Long> {

    Page<Notification> findByRecipientIdOrderByCreatedAtDesc(Long recipientId,
                                                             Pageable pageable);

    Page<Notification> findByRecipientIdAndReadAtIsNullOrderByCreatedAtDesc(
            Long recipientId, Pageable pageable);

    long countByRecipientIdAndReadAtIsNull(Long recipientId);

    Optional<Notification> findByIdAndRecipientId(Long id, Long recipientId);

    /**
     * Marks everything unread as read in one statement. Done in the database
     * rather than by loading rows, so "mark all read" costs the same whether
     * there are three or three thousand.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
           update Notification n
              set n.readAt = :now
            where n.recipient.id = :recipientId
              and n.readAt is null
           """)
    int markAllRead(@Param("recipientId") Long recipientId,
                    @Param("now") LocalDateTime now);
}
