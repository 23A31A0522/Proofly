-- Personal notifications.
--
-- Unlike audit_logs this IS foreign-keyed to users and cascades. An audit row
-- is a record of what happened and must outlive its actor; a notification is
-- one person's unread marker and is worthless once that person is gone.
--
-- read_at is nullable rather than a boolean flag: NULL means unread, and a
-- value records when it was read. A boolean would throw that away.

CREATE TABLE notifications (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    recipient_id BIGINT       NOT NULL,
    type         VARCHAR(40)  NOT NULL,
    message      VARCHAR(500) NOT NULL,
    entity_type  VARCHAR(40),
    entity_id    BIGINT,
    read_at      DATETIME(6),
    created_at   DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_notifications_recipient
        FOREIGN KEY (recipient_id) REFERENCES users (id) ON DELETE CASCADE
);

-- The query that runs on every page load: this user's unread count.
CREATE INDEX idx_notifications_recipient_read ON notifications (recipient_id, read_at);
CREATE INDEX idx_notifications_created ON notifications (created_at);
