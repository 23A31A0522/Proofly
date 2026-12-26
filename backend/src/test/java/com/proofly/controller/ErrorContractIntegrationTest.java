package com.proofly.controller;

import com.proofly.entity.Role;
import com.proofly.entity.User;
import com.proofly.repository.UserRepository;
import com.proofly.security.JwtService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Locks down the shape of error responses.
 *
 * These exist because of a bug that was invisible in development. The service
 * layer raises ResponseStatusException with a human-readable reason, and the
 * frontend shows that reason to the user. But Spring Boot only copies the
 * reason into the response body when server.error.include-message is set, and
 * nothing in this project set it -- spring-boot-devtools did, as one of its
 * development defaults.
 *
 * So every "Document not found" and "already archived" message was present on
 * a developer's machine and would have been absent in production, where
 * devtools is not on the classpath. No test caught it because no test asserted
 * on the message.
 *
 * The handler now builds these bodies itself, so the contract holds wherever
 * the application runs. Tests run without devtools, which is exactly what
 * makes them able to prove it.
 */
class ErrorContractIntegrationTest extends AbstractIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;

    private String employeeToken;

    @BeforeEach
    void setUp() {
        User employee = new User();
        employee.setFullName("Employee User");
        employee.setEmail("employee@proofly.test");
        employee.setPassword(passwordEncoder.encode("TestPass123"));
        employee.setRole(Role.EMPLOYEE);
        employee.setActive(true);
        employeeToken = jwtService.generateToken(userRepository.save(employee));
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    @Test
    @DisplayName("a 404 carries the reason the service gave, not an empty body")
    void notFoundCarriesItsMessage() throws Exception {
        mockMvc.perform(get("/api/documents/999999")
                        .header("Authorization", bearer(employeeToken)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("not found")))
                .andExpect(jsonPath("$.path").value("/api/documents/999999"));
    }

    @Test
    @DisplayName("a 409 carries the reason the service gave")
    void conflictCarriesItsMessage() throws Exception {
        // Registering an address that already exists is a 409 from the service.
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                 {"fullName":"Dup","email":"employee@proofly.test",
                                  "password":"TestPass123"}
                                 """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.not(org.hamcrest.Matchers.emptyOrNullString())));
    }

    @Test
    @DisplayName("an error body never leaks a stack trace")
    void errorsCarryNoStackTrace() throws Exception {
        mockMvc.perform(get("/api/documents/999999")
                        .header("Authorization", bearer(employeeToken)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.trace").doesNotExist())
                .andExpect(jsonPath("$.exception").doesNotExist());
    }

    @Test
    @DisplayName("a validation failure keeps both its message and its fieldErrors")
    void validationKeepsBothShapes() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.email").exists())
                .andExpect(jsonPath("$.fieldErrors.password").exists());
    }

    @Test
    @DisplayName("401 and 403 keep their own messages too")
    void authFailuresCarryMessages() throws Exception {
        mockMvc.perform(get("/api/users"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.not(org.hamcrest.Matchers.emptyOrNullString())));

        mockMvc.perform(get("/api/users")
                        .header("Authorization", bearer(employeeToken)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.not(org.hamcrest.Matchers.emptyOrNullString())));
    }
}
