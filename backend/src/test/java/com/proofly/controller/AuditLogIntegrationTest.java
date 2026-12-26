package com.proofly.controller;

import com.proofly.entity.Role;
import com.proofly.entity.User;
import com.proofly.repository.UserRepository;
import com.proofly.security.JwtService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AuditLogIntegrationTest extends AbstractIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;

    private User admin, employee, secondAdmin;
    private String adminToken, employeeToken, secondAdminToken;

    private User persist(String name, String email, Role role) {
        User user = new User();
        user.setFullName(name);
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode("TestPass123"));
        user.setRole(role);
        user.setActive(true);
        return userRepository.save(user);
    }

    private static String bearer(String token) { return "Bearer " + token; }

    @BeforeEach
    void seed() {
        admin = persist("Admin", "admin@proofly.test", Role.ADMIN);
        secondAdmin = persist("Second Admin", "second.admin@proofly.test", Role.ADMIN);
        employee = persist("Employee", "employee@proofly.test", Role.EMPLOYEE);
        adminToken = jwtService.generateToken(admin);
        secondAdminToken = jwtService.generateToken(secondAdmin);
        employeeToken = jwtService.generateToken(employee);
    }

    // ---------------- access ----------------

    @Test
    @DisplayName("an employee cannot read the audit trail -> 403")
    void employeeCannotRead() throws Exception {
        mockMvc.perform(get("/api/audit-logs")
                        .header("Authorization", bearer(employeeToken)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("an unauthenticated request is refused -> 401")
    void anonymousCannotRead() throws Exception {
        mockMvc.perform(get("/api/audit-logs"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("an admin can read the audit trail")
    void adminCanRead() throws Exception {
        mockMvc.perform(get("/api/audit-logs")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk());
    }

    // ---------------- immutability ----------------

    @Test
    @DisplayName("the trail exposes no write or delete endpoint")
    void trailIsAppendOnlyOverHttp() throws Exception {
        // Even for an admin: there is no handler, so Spring answers 405.
        mockMvc.perform(post("/api/audit-logs")
                        .header("Authorization", bearer(adminToken))
                        .contentType("application/json").content("{}"))
                .andExpect(status().isMethodNotAllowed());

        // No /{id} handler exists in any method, so these are 404 rather than 405.
        mockMvc.perform(delete("/api/audit-logs/1")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/audit-logs/1")
                        .header("Authorization", bearer(adminToken))
                        .contentType("application/json").content("{}"))
                .andExpect(status().isNotFound());
    }

    // ---------------- authentication events ----------------

    @Test
    @DisplayName("a failed login is recorded even though the request 401s")
    void failedLoginIsRecorded() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType("application/json")
                        .content("{\"email\":\"employee@proofly.test\","
                                + "\"password\":\"WrongPassword1\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/audit-logs?action=LOGIN_FAILED")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].actorEmail")
                        .value("employee@proofly.test"))
                .andExpect(jsonPath("$.content[0].details").value("Incorrect password"));
    }

    @Test
    @DisplayName("a login attempt on an unknown email is recorded")
    void unknownEmailIsRecorded() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType("application/json")
                        .content("{\"email\":\"nobody@proofly.test\","
                                + "\"password\":\"TestPass123\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/audit-logs?action=LOGIN_FAILED")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(jsonPath("$.content[0].actorEmail").value("nobody@proofly.test"))
                .andExpect(jsonPath("$.content[0].details")
                        .value("No account with that email"));
    }

    @Test
    @DisplayName("a successful login is recorded")
    void successfulLoginIsRecorded() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType("application/json")
                        .content("{\"email\":\"employee@proofly.test\","
                                + "\"password\":\"TestPass123\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/audit-logs?action=LOGIN_SUCCEEDED")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].actorId").value(employee.getId()));
    }

    @Test
    @DisplayName("a deactivated user cannot obtain a token, and the attempt is recorded")
    void deactivatedUserCannotLogIn() throws Exception {
        employee.setActive(false);
        userRepository.save(employee);

        mockMvc.perform(post("/api/auth/login")
                        .contentType("application/json")
                        .content("{\"email\":\"employee@proofly.test\","
                                + "\"password\":\"TestPass123\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/audit-logs?action=LOGIN_FAILED")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(jsonPath("$.content[0].details").value("Account is deactivated"));
    }

    // ---------------- administrative events ----------------

    @Test
    @DisplayName("a role change records who changed it, and from what to what")
    void roleChangeIsRecorded() throws Exception {
        mockMvc.perform(patch("/api/users/" + employee.getId() + "/role")
                        .header("Authorization", bearer(adminToken))
                        .contentType("application/json")
                        .content("{\"role\":\"MANAGER\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/audit-logs?action=USER_ROLE_CHANGED")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].actorId").value(admin.getId()))
                .andExpect(jsonPath("$.content[0].actorRole").value("ADMIN"))
                .andExpect(jsonPath("$.content[0].entityId").value(employee.getId()))
                .andExpect(jsonPath("$.content[0].details")
                        .value("employee@proofly.test: EMPLOYEE -> MANAGER"));
    }

    @Test
    @DisplayName("deactivating a user is recorded")
    void deactivationIsRecorded() throws Exception {
        mockMvc.perform(patch("/api/users/" + employee.getId() + "/status")
                        .header("Authorization", bearer(adminToken))
                        .contentType("application/json")
                        .content("{\"active\":false}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/audit-logs?action=USER_DEACTIVATED")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(jsonPath("$.content.length()").value(1));
    }

    // ---------------- document events ----------------

    @Test
    @DisplayName("upload, version, download and archive are all recorded against the document")
    void documentLifecycleIsRecorded() throws Exception {
        String body = mockMvc.perform(multipart("/api/documents")
                        .file(new MockMultipartFile("file", "spec.txt", "text/plain",
                                "one".getBytes(StandardCharsets.UTF_8)))
                        .param("title", "Spec")
                        .header("Authorization", bearer(employeeToken)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        long documentId = Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));

        mockMvc.perform(multipart("/api/documents/" + documentId + "/versions")
                        .file(new MockMultipartFile("file", "spec.txt", "text/plain",
                                "two".getBytes(StandardCharsets.UTF_8)))
                        .header("Authorization", bearer(employeeToken)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/documents/" + documentId + "/download")
                        .header("Authorization", bearer(employeeToken)))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/documents/" + documentId + "/archive")
                        .header("Authorization", bearer(employeeToken)))
                .andExpect(status().isOk());

        // Everything that touched this document, newest first.
        mockMvc.perform(get("/api/audit-logs?entityType=Document&entityId=" + documentId)
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(4))
                .andExpect(jsonPath("$.content[0].action").value("DOCUMENT_ARCHIVED"))
                .andExpect(jsonPath("$.content[1].action").value("DOCUMENT_DOWNLOADED"))
                .andExpect(jsonPath("$.content[2].action").value("VERSION_ADDED"))
                .andExpect(jsonPath("$.content[3].action").value("DOCUMENT_UPLOADED"));
    }

    @Test
    @DisplayName("the actor snapshot survives a later rename of that user")
    void actorSnapshotIsNotRewrittenByLaterChanges() throws Exception {
        mockMvc.perform(patch("/api/users/" + employee.getId() + "/status")
                        .header("Authorization", bearer(adminToken))
                        .contentType("application/json")
                        .content("{\"active\":false}"))
                .andExpect(status().isOk());

        // A different admin renames the actor after the event was recorded.
        // It has to be a different one: the JWT subject is the email, so an
        // admin who renames themselves invalidates their own token.
        mockMvc.perform(put("/api/users/" + admin.getId())
                        .header("Authorization", bearer(secondAdminToken))
                        .contentType("application/json")
                        .content("{\"fullName\":\"Admin Renamed\","
                                + "\"email\":\"renamed@proofly.test\"}"))
                .andExpect(status().isOk());

        // History still shows the email that was in force at the time.
        mockMvc.perform(get("/api/audit-logs?action=USER_DEACTIVATED")
                        .header("Authorization", bearer(secondAdminToken)))
                .andExpect(jsonPath("$.content[0].actorEmail").value("admin@proofly.test"));
    }
}
