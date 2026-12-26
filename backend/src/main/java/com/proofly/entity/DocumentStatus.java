package com.proofly.entity;

/** Lifecycle states a document moves through. */
public enum DocumentStatus {
    DRAFT,
    PENDING_APPROVAL,
    APPROVED,
    REJECTED,
    ARCHIVED
}
