package com.proofly.controller;

import com.proofly.entity.Role;
import com.proofly.entity.User;
import com.proofly.repository.UserRepository;
import com.proofly.security.JwtService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Exercises the real filter chain end to end against in-memory H2:
 * JwtAuthenticationFilter, @PreAuthorize, the entry point and the
 * access-denied handler all participate.
 */
class UserControllerIntegrationTest extends AbstractIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;

    private User admin;
    private User employee;
    private String adminToken;
    private String employeeToken;

    private User persist(String name, String email, Role role) {
        User user = new User();
        user.setFullName(name);
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode("TestPass123"));
        user.setRole(role);
        user.setActive(true);
        return userRepository.save(user);
    }

    @BeforeEach
    void setUp() {
        admin = persist("Admin User", "admin@proofly.test", Role.ADMIN);
        employee = persist("Employee User", "employee@proofly.test", Role.EMPLOYEE);
        adminToken = jwtService.generateToken(admin);
        employeeToken = jwtService.generateToken(employee);
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    // ---------------- authentication ----------------

    @Test
    @DisplayName("no token on an admin endpoint -> 401")
    void listWithoutTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/users"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("any authenticated role may read its own profile")
    void employeeCanReadOwnProfile() throws Exception {
        mockMvc.perform(get("/api/users/me").header("Authorization", bearer(employeeToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("employee@proofly.test"))
                .andExpect(jsonPath("$.role").value("EMPLOYEE"))
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    // ---------------- role-based access control ----------------

    @Test
    @DisplayName("EMPLOYEE is refused the admin list -> 403")
    void employeeCannotListUsers() throws Exception {
        mockMvc.perform(get("/api/users").header("Authorization", bearer(employeeToken)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("ADMIN may list users -> 200")
    void adminCanListUsers() throws Exception {
        mockMvc.perform(get("/api/users").header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2));
    }

    @Test
    @DisplayName("EMPLOYEE cannot create users -> 403")
    void employeeCannotCreateUsers() throws Exception {
        mockMvc.perform(post("/api/users")
                        .header("Authorization", bearer(employeeToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"X\",\"email\":\"x@proofly.test\",\"password\":\"TestPass123\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isForbidden());
    }

    // ---------------- user management ----------------

    @Test
    @DisplayName("ADMIN creates a MANAGER -> 201, no password echoed")
    void adminCanCreateManager() throws Exception {
        mockMvc.perform(post("/api/users")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Manager User\",\"email\":\"manager@proofly.test\",\"password\":\"TestPass123\",\"role\":\"MANAGER\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    @DisplayName("duplicate email -> 409")
    void duplicateEmailIsRejected() throws Exception {
        mockMvc.perform(post("/api/users")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Clash\",\"email\":\"employee@proofly.test\",\"password\":\"TestPass123\",\"role\":\"EMPLOYEE\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("invalid payload -> 400 with per-field messages")
    void validationFailureReportsFields() throws Exception {
        mockMvc.perform(post("/api/users")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"\",\"email\":\"not-an-email\",\"password\":\"short\",\"role\":\"EMPLOYEE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.email").exists())
                .andExpect(jsonPath("$.fieldErrors.password").exists())
                .andExpect(jsonPath("$.fieldErrors.fullName").exists());
    }

    @Test
    @DisplayName("search filters by name or email")
    void searchNarrowsResults() throws Exception {
        mockMvc.perform(get("/api/users").param("search", "employee")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].email").value("employee@proofly.test"));
    }

    @Test
    @DisplayName("filter by role returns only that role")
    void filterByRole() throws Exception {
        mockMvc.perform(get("/api/users").param("role", "ADMIN")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].role").value("ADMIN"));
    }

    @Test
    @DisplayName("unknown user id -> 404")
    void unknownUserIsNotFound() throws Exception {
        mockMvc.perform(get("/api/users/999999").header("Authorization", bearer(adminToken)))
                .andExpect(status().isNotFound());
    }

    // ---------------- privilege guards ----------------

    @Test
    @DisplayName("admin cannot change their own role -> 403")
    void adminCannotChangeOwnRole() throws Exception {
        mockMvc.perform(patch("/api/users/" + admin.getId() + "/role")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"EMPLOYEE\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("admin cannot deactivate their own account -> 403")
    void adminCannotDeactivateSelf() throws Exception {
        mockMvc.perform(patch("/api/users/" + admin.getId() + "/status")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("admin promotes an employee to MANAGER")
    void adminCanPromoteEmployee() throws Exception {
        mockMvc.perform(patch("/api/users/" + employee.getId() + "/role")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"MANAGER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("MANAGER"));
    }

    @Test
    @DisplayName("deactivating a user invalidates their existing token -> 401")
    void deactivatedUserCannotAuthenticate() throws Exception {
        mockMvc.perform(get("/api/users/me").header("Authorization", bearer(employeeToken)))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/users/" + employee.getId() + "/status")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(get("/api/users/me").header("Authorization", bearer(employeeToken)))
                .andExpect(status().isUnauthorized());
    }

    // ---------------- reviewer lookup ----------------

    @Test
    @DisplayName("an employee can list reviewers, which the user list denies them")
    void employeeMayListReviewers() throws Exception {
        mockMvc.perform(get("/api/users/reviewers")
                        .header("Authorization", bearer(employeeToken)))
                .andExpect(status().isOk());

        // The contrast that makes the previous line meaningful.
        mockMvc.perform(get("/api/users")
                        .header("Authorization", bearer(employeeToken)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("reviewers are managers and admins only, never employees")
    void reviewersExcludeEmployees() throws Exception {
        persist("Review Manager", "reviewer@proofly.test", Role.MANAGER);

        mockMvc.perform(get("/api/users/reviewers")
                        .header("Authorization", bearer(employeeToken)))
                .andExpect(jsonPath("$[?(@.role == 'EMPLOYEE')]").isEmpty());
    }

    @Test
    @DisplayName("the reviewer list exposes no email address")
    void reviewersCarryNoEmail() throws Exception {
        mockMvc.perform(get("/api/users/reviewers")
                        .header("Authorization", bearer(employeeToken)))
                .andExpect(jsonPath("$[0].id").exists())
                .andExpect(jsonPath("$[0].fullName").exists())
                .andExpect(jsonPath("$[0].role").exists())
                .andExpect(jsonPath("$[0].email").doesNotExist())
                .andExpect(jsonPath("$[0].password").doesNotExist());
    }

    @Test
    @DisplayName("a deactivated reviewer drops out of the list")
    void deactivatedReviewersAreExcluded() throws Exception {
        User reviewer = persist("Review Manager", "reviewer@proofly.test", Role.MANAGER);

        mockMvc.perform(get("/api/users/reviewers")
                        .header("Authorization", bearer(employeeToken)))
                .andExpect(jsonPath("$[?(@.fullName == 'Review Manager')]").exists());

        mockMvc.perform(patch("/api/users/" + reviewer.getId() + "/status")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/users/reviewers")
                        .header("Authorization", bearer(employeeToken)))
                .andExpect(jsonPath("$[?(@.fullName == 'Review Manager')]").isEmpty());
    }

    @Test
    @DisplayName("reviewers require a token")
    void reviewersRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/users/reviewers"))
                .andExpect(status().isUnauthorized());
    }

    // ---------------- password reset ----------------

    @Test
    @DisplayName("an admin can reset a password, and the user signs in with the new one")
    void adminCanResetPassword() throws Exception {
        mockMvc.perform(patch("/api/users/" + employee.getId() + "/password")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"BrandNewPass9\"}"))
                .andExpect(status().isOk())
                // The response must never echo the credential back.
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.newPassword").doesNotExist());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"employee@proofly.test\","
                                + "\"password\":\"BrandNewPass9\"}"))
                .andExpect(status().isOk());

        // And the old one stops working.
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"employee@proofly.test\","
                                + "\"password\":\"TestPass123\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("an employee cannot reset anyone's password, their own included")
    void employeeCannotResetPasswords() throws Exception {
        mockMvc.perform(patch("/api/users/" + admin.getId() + "/password")
                        .header("Authorization", bearer(employeeToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"TakeoverPass1\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/users/" + employee.getId() + "/password")
                        .header("Authorization", bearer(employeeToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"TakeoverPass1\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("a short password is refused")
    void shortPasswordIsRejected() throws Exception {
        mockMvc.perform(patch("/api/users/" + employee.getId() + "/password")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"short\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors").exists());
    }

    @Test
    @DisplayName("resetting an unknown user is 404")
    void resetUnknownUserIsNotFound() throws Exception {
        mockMvc.perform(patch("/api/users/999999/password")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"BrandNewPass9\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("the reset is written to the audit trail, without the password")
    void resetIsAudited() throws Exception {
        mockMvc.perform(patch("/api/users/" + employee.getId() + "/password")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"BrandNewPass9\"}"))
                .andExpect(status().isOk());

        String body = mockMvc.perform(get("/api/audit-logs?action=USER_PASSWORD_RESET")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].entityType").value("User"))
                .andReturn().getResponse().getContentAsString();

        org.assertj.core.api.Assertions.assertThat(body)
                .doesNotContain("BrandNewPass9");
    }
}


