package com.proofly.entity;

/**
 * Stored as a string. Add new constants; never rename or remove an existing
 * one, or rows already written stop mapping -- the same rule as AuditAction.
 */
public enum NotificationType {
    APPROVAL_REQUESTED,
    APPROVAL_GRANTED,
    APPROVAL_REJECTED
}
