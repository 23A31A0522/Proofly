-- Documents and their versions.
--
-- A document is the logical thing people talk about ("Q4 Policy"); a version
-- is one immutable file belonging to it. Even the first upload creates a
-- version row, so history is uniform and no file record is ever overwritten.

CREATE TABLE documents (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    title               VARCHAR(200) NOT NULL,
    description         VARCHAR(1000),
    owner_id            BIGINT       NOT NULL,
    status              VARCHAR(30)  NOT NULL,
    current_version_no  INT          NOT NULL DEFAULT 0,
    created_at          DATETIME(6),
    updated_at          DATETIME(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_documents_owner
        FOREIGN KEY (owner_id) REFERENCES users (id)
);

CREATE INDEX idx_documents_owner  ON documents (owner_id);
CREATE INDEX idx_documents_status ON documents (status);

CREATE TABLE document_versions (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    document_id        BIGINT       NOT NULL,
    version_number     INT          NOT NULL,
    stored_filename    VARCHAR(255) NOT NULL,
    original_filename  VARCHAR(255) NOT NULL,
    content_type       VARCHAR(120) NOT NULL,
    file_size          BIGINT       NOT NULL,
    checksum_sha256    VARCHAR(64)  NOT NULL,
    change_note        VARCHAR(1000),
    created_by         BIGINT       NOT NULL,
    created_at         DATETIME(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_document_versions_number
        UNIQUE (document_id, version_number),
    CONSTRAINT fk_document_versions_document
        FOREIGN KEY (document_id) REFERENCES documents (id),
    CONSTRAINT fk_document_versions_author
        FOREIGN KEY (created_by) REFERENCES users (id)
);

CREATE INDEX idx_document_versions_document ON document_versions (document_id);
