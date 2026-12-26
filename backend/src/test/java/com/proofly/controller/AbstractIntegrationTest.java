package com.proofly.controller;

import com.proofly.repository.ApprovalRepository;
import com.proofly.repository.AuditLogRepository;
import com.proofly.repository.DocumentRepository;
import com.proofly.repository.DocumentVersionRepository;
import com.proofly.repository.NotificationRepository;
import com.proofly.repository.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

/**
 * Shared setup for integration tests.
 *
 * The H2 database is kept alive for the whole run (DB_CLOSE_DELAY=-1), so
 * rows written by one test class are still there for the next. Each class
 * clearing only its own tables does not work: deleting users fails once some
 * other class has left documents pointing at them.
 *
 * This wipes every table in foreign-key-safe order before each test, which is
 * also the one place to update when a new table is added.
 */
@SpringBootTest
@AutoConfigureMockMvc
abstract class AbstractIntegrationTest {

    @Autowired private ApprovalRepository approvals;
    @Autowired private AuditLogRepository auditLogs;
    @Autowired private DocumentVersionRepository documentVersions;
    @Autowired private DocumentRepository documents;
    @Autowired private NotificationRepository notifications;
    @Autowired private UserRepository users;

    @BeforeEach
    void resetDatabase() {
        // Children before parents. audit_logs has no foreign keys by design,
        // but is cleared so per-test entry counts are predictable.
        auditLogs.deleteAll();
        // notifications are foreign-keyed to users, so they go before them.
        notifications.deleteAll();
        approvals.deleteAll();
        documentVersions.deleteAll();
        documents.deleteAll();
        users.deleteAll();
    }
}
