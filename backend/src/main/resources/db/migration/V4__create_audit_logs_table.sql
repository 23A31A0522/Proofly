-- Audit trail.
--
-- Deliberately NOT foreign-keyed to users. The trail must outlive the rows it
-- describes: if a user row is ever removed, its audit history has to survive
-- rather than cascade away or block the delete. The actor's email and role are
-- snapshotted at the time of the event for the same reason -- a later rename or
-- demotion must not rewrite history.
--
-- There is no UPDATE or DELETE path to this table anywhere in the application.

CREATE TABLE audit_logs (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    actor_id     BIGINT,
    actor_email  VARCHAR(180),
    actor_role   VARCHAR(20),
    action       VARCHAR(40)  NOT NULL,
    entity_type  VARCHAR(40),
    entity_id    BIGINT,
    details      VARCHAR(1000),
    ip_address   VARCHAR(45),
    created_at   DATETIME(6)  NOT NULL,
    PRIMARY KEY (id)
);

CREATE INDEX idx_audit_created ON audit_logs (created_at);
CREATE INDEX idx_audit_actor ON audit_logs (actor_id);
CREATE INDEX idx_audit_action ON audit_logs (action);
CREATE INDEX idx_audit_entity ON audit_logs (entity_type, entity_id);
