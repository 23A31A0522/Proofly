package com.proofly.dto.response;

import com.proofly.entity.Role;

public record RegisterResponse(
    Long id,
    String fullName,
    String email,
    Role role
) {}
