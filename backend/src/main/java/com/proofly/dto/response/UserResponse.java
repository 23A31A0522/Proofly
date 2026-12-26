package com.proofly.dto.response;

import com.proofly.entity.Role;
import com.proofly.entity.User;

import java.time.LocalDateTime;

/**
 * Read-only view of a user that is safe to return over the API.
 * The password hash is deliberately absent — the entity is never
 * serialised directly.
 */
public record UserResponse(
        Long id,
        String fullName,
        String email,
        Role role,
        boolean active,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getRole(),
                user.isActive(),
                user.getCreatedAt(),
                user.getUpdatedAt()
        );
    }
}
