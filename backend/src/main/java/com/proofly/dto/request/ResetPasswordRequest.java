package com.proofly.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * An admin setting another user's password.
 *
 * There is no "current password" field: this is an administrative reset, not
 * a self-service change. The admin's own authority is the authorisation, and
 * the act is written to the audit log.
 */
public record ResetPasswordRequest(
        @NotBlank @Size(min = 8, max = 100) String newPassword
) {}
