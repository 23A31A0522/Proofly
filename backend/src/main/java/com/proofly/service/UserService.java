package com.proofly.service;

import com.proofly.dto.request.CreateUserRequest;
import com.proofly.dto.request.UpdateRoleRequest;
import com.proofly.dto.request.UpdateUserRequest;
import com.proofly.dto.response.UserResponse;
import com.proofly.entity.Role;
import com.proofly.entity.User;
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

    public UserService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public Page<UserResponse> search(String search, Role role,
                                     Boolean active, Pageable pageable) {
        String term = (search == null || search.isBlank()) ? null : search.trim();
        return userRepository.search(term, role, active, pageable)
                .map(UserResponse::from);
    }

    @Transactional(readOnly = true)
    public UserResponse getById(Long id) {
        return UserResponse.from(findOrThrow(id));
    }

    @Transactional
    public UserResponse create(CreateUserRequest request) {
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

        return UserResponse.from(userRepository.save(user));
    }

    @Transactional
    public UserResponse update(Long id, UpdateUserRequest request) {
        User user = findOrThrow(id);

        if (userRepository.existsByEmailAndIdNot(request.email(), id)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Email already registered");
        }

        user.setFullName(request.fullName());
        user.setEmail(request.email());

        return UserResponse.from(userRepository.save(user));
    }

    /**
     * An admin may not change their own role: that is the escalation /
     * self-lockout path, and it would let the last admin demote themselves.
     */
    @Transactional
    public UserResponse updateRole(Long id, UpdateRoleRequest request, Long actingUserId) {
        if (id.equals(actingUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "You cannot change your own role");
        }

        User user = findOrThrow(id);
        user.setRole(request.role());

        return UserResponse.from(userRepository.save(user));
    }

    /** Deactivation is reversible and preserves the row, unlike deletion. */
    @Transactional
    public UserResponse setActive(Long id, boolean active, Long actingUserId) {
        if (id.equals(actingUserId) && !active) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "You cannot deactivate your own account");
        }

        User user = findOrThrow(id);
        user.setActive(active);

        return UserResponse.from(userRepository.save(user));
    }

    private User findOrThrow(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "User not found: " + id));
    }
}
