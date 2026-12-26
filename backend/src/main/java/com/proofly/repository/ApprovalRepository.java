package com.proofly.repository;

import com.proofly.entity.Approval;
import com.proofly.entity.ApprovalStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ApprovalRepository extends JpaRepository<Approval, Long> {

    boolean existsByDocumentIdAndStatus(Long documentId, ApprovalStatus status);

    List<Approval> findByDocumentIdOrderByCreatedAtDesc(Long documentId);

    /**
     * Queue listing. assigneeId scopes a reviewer to their own queue and
     * requesterId scopes an employee to what they submitted; admins pass
     * null for both and see everything.
     */
    @Query("""
            SELECT a FROM Approval a
            WHERE (:assigneeId IS NULL OR a.assignedTo.id = :assigneeId)
              AND (:requesterId IS NULL OR a.requestedBy.id = :requesterId)
              AND (:status IS NULL OR a.status = :status)
            """)
    Page<Approval> search(@Param("assigneeId") Long assigneeId,
                          @Param("requesterId") Long requesterId,
                          @Param("status") ApprovalStatus status,
                          Pageable pageable);
}
