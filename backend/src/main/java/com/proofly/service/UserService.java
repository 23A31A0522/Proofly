package com.proofly.service;

import com.proofly.dto.request.CreateUserRequest;
import com.proofly.dto.request.UpdateRoleRequest;
import com.proofly.dto.request.ResetPasswordRequest;
import com.proofly.dto.request.UpdateUserRequest;
import java.util.List;

import com.proofly.dto.response.ReviewerResponse;
import com.proofly.dto.response.UserResponse;
import com.proofly.entity.Role;
import com.proofly.entity.User;
import com.proofly.entity.AuditAction;
import com.proofly.repository.UserRepository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    public UserService(UserRepository userRepository,
                       AuditService auditService,
                       PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public Page<UserResponse> search(String search, Role role,
                                     Boolean active, Pageable pageable) {
        String term = (search == null || search.isBlank()) ? null : search.trim();
        return userRepository.search(term, role, active, pageable)
                .map(UserResponse::from);
    }

    /**
     * The people an approval may be assigned to.
     *
     * Open to any authenticated user, unlike the rest of this service: an
     * employee cannot submit work for review without knowing who can review
     * it. The response carries only an id, a name and a role.
     */
    @Transactional(readOnly = true)
    public List<ReviewerResponse> reviewers() {
        return userRepository
                .findByActiveTrueAndRoleInOrderByFullNameAsc(
                        List.of(Role.MANAGER, Role.ADMIN))
                .stream()
                .map(ReviewerResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public UserResponse getById(Long id) {
        return UserResponse.from(findOrThrow(id));
    }

    @Transactional
    public UserResponse create(CreateUserRequest request, User actor) {
        if (userRepository.existsByEmail(request.email())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Email already registered");
        }

        User user = new User();
        user.setFullName(request.fullName());
        user.setEmail(request.email());
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setRole(request.role());
        user.setActive(true);

        User saved = userRepository.save(user);
        auditService.record(AuditAction.USER_CREATED, "User", saved.getId(),
                "Created " + saved.getEmail() + " as " + saved.getRole(), actor);

        return UserResponse.from(saved);
    }

    @Transactional
    public UserResponse update(Long id, UpdateUserRequest request, User actor) {
        User user = findOrThrow(id);

        if (userRepository.existsByEmailAndIdNot(request.email(), id)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Email already registered");
        }

        String previousEmail = user.getEmail();
        user.setFullName(request.fullName());
        user.setEmail(request.email());

        User saved = userRepository.save(user);
        auditService.record(AuditAction.USER_UPDATED, "User", saved.getId(),
                previousEmail.equals(saved.getEmail())
                        ? "Updated details"
                        : "Email changed from " + previousEmail + " to " + saved.getEmail(),
                actor);

        return UserResponse.from(saved);
    }

    /**
     * An admin may not change their own role: that is the escalation /
     * self-lockout path, and it would let the last admin demote themselves.
     */
    /**
     * Sets a user's password on their behalf.
     *
     * Note what this does NOT do: the JWT subject is the user's email, not a
     * password hash or a token version, so tokens already issued to this user
     * keep working until they expire. Closing that would mean a token version
     * column bumped on every credential change -- worth doing before this is
     * ever used to lock out a compromised account, and not worth pretending
     * is already true.
     *
     * The new password is never logged and never returned.
     */
    @Transactional
    public UserResponse resetPassword(Long id, ResetPasswordRequest request,
                                      User actor) {
        User user = findOrThrow(id);
        user.setPassword(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);

        auditService.record(AuditAction.USER_PASSWORD_RESET, "User", id,
                "Password reset for " + user.getEmail(), actor);

        return UserResponse.from(user);
    }

    @Transactional
    public UserResponse updateRole(Long id, UpdateRoleRequest request, User actor) {
        if (id.equals(actor.getId())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "You cannot change your own role");
        }

        User user = findOrThrow(id);
        Role previousRole = user.getRole();
        user.setRole(request.role());

        User saved = userRepository.save(user);
        auditService.record(AuditAction.USER_ROLE_CHANGED, "User", saved.getId(),
                saved.getEmail() + ": " + previousRole + " -> " + saved.getRole(), actor);

        return UserResponse.from(saved);
    }

    /** Deactivation is reversible and preserves the row, unlike deletion. */
    @Transactional
    public UserResponse setActive(Long id, boolean active, User actor) {
        if (id.equals(actor.getId()) && !active) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "You cannot deactivate your own account");
        }

        User user = findOrThrow(id);
        user.setActive(active);

        User saved = userRepository.save(user);
        auditService.record(
                active ? AuditAction.USER_ACTIVATED : AuditAction.USER_DEACTIVATED,
                "User", saved.getId(), saved.getEmail(), actor);

        return UserResponse.from(saved);
    }

    private User findOrThrow(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "User not found: " + id));
    }
}
