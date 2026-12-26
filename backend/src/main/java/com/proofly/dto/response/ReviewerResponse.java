package com.proofly.dto.response;

import com.proofly.entity.Role;
import com.proofly.entity.User;

/**
 * A reviewer an employee may assign work to.
 *
 * Deliberately not {@link UserResponse}. Submitting for approval needs a name
 * to choose from and an id to send, and nothing else — so email, status and
 * timestamps are not included. Any authenticated user can read this, which is
 * only acceptable because of how little it carries.
 */
public record ReviewerResponse(
        Long id,
        String fullName,
        Role role
) {
    public static ReviewerResponse from(User user) {
        return new ReviewerResponse(user.getId(), user.getFullName(), user.getRole());
    }
}
