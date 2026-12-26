-- Baseline schema for Proofly.
--
-- On a database that already contains `users` (created earlier by Hibernate's
-- ddl-auto), Flyway baselines instead of running this, and IF NOT EXISTS makes
-- it a no-op either way. On a fresh database this builds the table.
--
-- From here on, the schema is owned by these files, not by Hibernate.

CREATE TABLE IF NOT EXISTS users (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    full_name   VARCHAR(120) NOT NULL,
    email       VARCHAR(180) NOT NULL,
    password    VARCHAR(255) NOT NULL,
    role        VARCHAR(20)  NOT NULL,
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  DATETIME(6),
    updated_at  DATETIME(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email)
);
