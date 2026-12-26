package com.proofly.dto.request;

import com.proofly.entity.Role;
import jakarta.validation.constraints.NotNull;

/** Role assignment is its own endpoint so it is explicit and auditable. */
public record UpdateRoleRequest(
        @NotNull Role role
) {}
