package com.proofly.service;

import com.proofly.dto.request.LoginRequest;
import com.proofly.dto.request.RegisterRequest;
import com.proofly.dto.response.LoginResponse;
import com.proofly.dto.response.RegisterResponse;
import com.proofly.entity.AuditAction;
import com.proofly.entity.Role;
import com.proofly.entity.User;
import com.proofly.repository.UserRepository;
import com.proofly.security.JwtService;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditService auditService;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            AuditService auditService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditService = auditService;
    }

    @Transactional
    public RegisterResponse register(RegisterRequest request) {

        if (userRepository.existsByEmail(request.email())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Email already registered");
        }

        User user = new User();
        user.setFullName(request.fullName());
        user.setEmail(request.email());
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setRole(Role.EMPLOYEE);

        User savedUser = userRepository.save(user);

        auditService.record(AuditAction.USER_REGISTERED, "User", savedUser.getId(),
                "Self-registered as " + savedUser.getRole(), savedUser);

        return new RegisterResponse(
                savedUser.getId(),
                savedUser.getFullName(),
                savedUser.getEmail(),
                savedUser.getRole()
        );
    }

    public LoginResponse login(LoginRequest request) {

        // Failed attempts are recorded in their own transaction, so the 401
        // that ends this request cannot discard the evidence. The reason is
        // never revealed to the caller, only to the trail.
        User user = userRepository.findByEmail(request.email()).orElse(null);

        if (user == null) {
            auditService.recordIndependently(AuditAction.LOGIN_FAILED, null,
                    request.email(), null, "User", null, "No account with that email");
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }

        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            auditService.recordIndependently(AuditAction.LOGIN_FAILED, user.getId(),
                    user.getEmail(), user.getRole(), "User", user.getId(),
                    "Incorrect password");
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }

        if (!user.isActive()) {
            auditService.recordIndependently(AuditAction.LOGIN_FAILED, user.getId(),
                    user.getEmail(), user.getRole(), "User", user.getId(),
                    "Account is deactivated");
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }

        auditService.recordIndependently(AuditAction.LOGIN_SUCCEEDED, user.getId(),
                user.getEmail(), user.getRole(), "User", user.getId(), null);

        String token = jwtService.generateToken(user);

        return new LoginResponse(
                token,
                "Bearer",
                jwtService.getExpiresInSeconds(),
                user.getEmail(),
                user.getRole()
        );
    }
}
