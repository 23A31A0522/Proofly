package com.proofly.entity;

/**
 * The recorded event types.
 *
 * Stored as strings, so renaming a constant would orphan existing history.
 * Add new values; do not rename or remove old ones.
 */
public enum AuditAction {

    // Authentication
    LOGIN_SUCCEEDED,
    LOGIN_FAILED,
    USER_REGISTERED,

    // User administration
    USER_CREATED,
    USER_UPDATED,
    USER_ROLE_CHANGED,
    USER_ACTIVATED,
    USER_DEACTIVATED,
    USER_PASSWORD_RESET,

    // Documents
    DOCUMENT_UPLOADED,
    DOCUMENT_UPDATED,
    DOCUMENT_ARCHIVED,
    DOCUMENT_DOWNLOADED,
    VERSION_ADDED,
    VERSION_RESTORED,

    // Approvals
    APPROVAL_REQUESTED,
    APPROVAL_GRANTED,
    APPROVAL_REJECTED
}
