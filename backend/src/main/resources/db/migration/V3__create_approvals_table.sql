-- Approval requests.
--
-- An approval points at the exact VERSION that was submitted, not just the
-- document. Without that, a decision could not be traced back to the bytes
-- the reviewer actually saw.
--
-- Rows are never deleted or rewritten after a decision: the table is the
-- approval history.

CREATE TABLE approvals (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    document_id        BIGINT       NOT NULL,
    version_id         BIGINT       NOT NULL,
    requested_by       BIGINT       NOT NULL,
    assigned_to        BIGINT       NOT NULL,
    status             VARCHAR(20)  NOT NULL,
    submission_note    VARCHAR(1000),
    decision_comments  VARCHAR(1000),
    decided_at         DATETIME(6),
    created_at         DATETIME(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_approvals_document
        FOREIGN KEY (document_id) REFERENCES documents (id),
    CONSTRAINT fk_approvals_version
        FOREIGN KEY (version_id) REFERENCES document_versions (id),
    CONSTRAINT fk_approvals_requester
        FOREIGN KEY (requested_by) REFERENCES users (id),
    CONSTRAINT fk_approvals_reviewer
        FOREIGN KEY (assigned_to) REFERENCES users (id)
);

CREATE INDEX idx_approvals_document ON approvals (document_id);
CREATE INDEX idx_approvals_assignee ON approvals (assigned_to, status);
CREATE INDEX idx_approvals_requester ON approvals (requested_by);
