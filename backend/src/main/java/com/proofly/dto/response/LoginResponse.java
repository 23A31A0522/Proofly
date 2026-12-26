package com.proofly.dto.response;

import com.proofly.entity.Role;

public record LoginResponse(
        String accessToken,
        String tokenType,
        long expiresIn,
        String email,
        Role role
) {}
