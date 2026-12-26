package com.proofly.controller;

import com.proofly.dto.request.CreateUserRequest;
import com.proofly.dto.request.UpdateRoleRequest;
import com.proofly.dto.request.UpdateStatusRequest;
import com.proofly.dto.request.ResetPasswordRequest;
import com.proofly.dto.request.UpdateUserRequest;
import com.proofly.dto.response.ReviewerResponse;
import com.proofly.dto.response.UserResponse;
import com.proofly.entity.Role;
import com.proofly.entity.User;
import com.proofly.service.UserService;

import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    /**
     * The caller's own profile. Open to any authenticated role.
     *
     * JwtAuthenticationFilter puts the User entity in as the principal,
     * so @AuthenticationPrincipal injects it directly. The role is never
     * read from the request — only from the token-resolved user.
     */
    @GetMapping("/me")
    public UserResponse getCurrentUser(@AuthenticationPrincipal User user) {
        return UserResponse.from(user);
    }

    // ---------------------------------------------------------------
    // Administration. Every method below is ADMIN-only; the check is
    // enforced server-side by @PreAuthorize, never by the client.
    // ---------------------------------------------------------------

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public Page<UserResponse> list(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) Boolean active,
            @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.ASC)
            Pageable pageable) {

        return userService.search(search, role, active, pageable);
    }

    /**
     * The reviewers an approval may be assigned to. Open to any signed-in
     * user, and carrying only id, name and role -- see ReviewerResponse.
     *
     * Declared before /{id} so "reviewers" is not read as an id.
     */
    @GetMapping("/reviewers")
    public List<ReviewerResponse> reviewers() {
        return userService.reviewers();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public UserResponse getById(@PathVariable Long id) {
        return userService.getById(id);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse create(@Valid @RequestBody CreateUserRequest request,
                               @AuthenticationPrincipal User actingUser) {
        return userService.create(request, actingUser);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public UserResponse update(@PathVariable Long id,
                               @Valid @RequestBody UpdateUserRequest request,
                               @AuthenticationPrincipal User actingUser) {
        return userService.update(id, request, actingUser);
    }

    /**
     * Administrative password reset. Admin-only, audited, and the new password
     * is neither echoed back nor logged.
     */
    @PatchMapping("/{id}/password")
    @PreAuthorize("hasRole('ADMIN')")
    public UserResponse resetPassword(@PathVariable Long id,
                                      @Valid @RequestBody ResetPasswordRequest request,
                                      @AuthenticationPrincipal User actor) {
        return userService.resetPassword(id, request, actor);
    }

    @PatchMapping("/{id}/role")
    @PreAuthorize("hasRole('ADMIN')")
    public UserResponse updateRole(@PathVariable Long id,
                                   @Valid @RequestBody UpdateRoleRequest request,
                                   @AuthenticationPrincipal User actingUser) {
        return userService.updateRole(id, request, actingUser);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public UserResponse updateStatus(@PathVariable Long id,
                                     @Valid @RequestBody UpdateStatusRequest request,
                                     @AuthenticationPrincipal User actingUser) {
        return userService.setActive(id, request.active(), actingUser);
    }
}
