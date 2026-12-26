package com.proofly.repository;

import com.proofly.entity.Document;
import com.proofly.entity.DocumentStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DocumentRepository extends JpaRepository<Document, Long> {

    /**
     * Listing with optional filters. ownerId is applied when the caller may
     * only see their own documents; passing null means no ownership
     * restriction (admins and managers).
     */
    @Query("""
            SELECT d FROM Document d
            WHERE (:ownerId IS NULL OR d.owner.id = :ownerId)
              AND (:status IS NULL OR d.status = :status)
              AND (:search IS NULL
                   OR LOWER(d.title) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(d.description) LIKE LOWER(CONCAT('%', :search, '%')))
            """)
    Page<Document> search(@Param("ownerId") Long ownerId,
                          @Param("status") DocumentStatus status,
                          @Param("search") String search,
                          Pageable pageable);
}
