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

class DocumentComparisonIntegrationTest extends AbstractIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;

    private String ownerToken, otherToken, managerToken;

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
        ownerToken = jwtService.generateToken(
                persist("Owner", "owner@proofly.test", Role.EMPLOYEE));
        otherToken = jwtService.generateToken(
                persist("Other", "other@proofly.test", Role.EMPLOYEE));
        managerToken = jwtService.generateToken(
                persist("Manager", "manager@proofly.test", Role.MANAGER));
    }

    /** Uploads a document with the given first-version content. */
    private long upload(String filename, String contentType, String body)
            throws Exception {
        String response = mockMvc.perform(multipart("/api/documents")
                        .file(new MockMultipartFile("file", filename, contentType,
                                body.getBytes(StandardCharsets.UTF_8)))
                        .param("title", "Doc")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        return Long.parseLong(response.replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    private void addVersion(long documentId, String filename, String contentType,
                            String body) throws Exception {
        mockMvc.perform(multipart("/api/documents/" + documentId + "/versions")
                        .file(new MockMultipartFile("file", filename, contentType,
                                body.getBytes(StandardCharsets.UTF_8)))
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isCreated());
    }

    // ---------------- the diff itself ----------------

    @Test
    @DisplayName("an edited line shows as one removal and one addition, with context")
    void comparesEditedText() throws Exception {
        long id = upload("notes.txt", "text/plain", "alpha\nbeta\ngamma\n");
        addVersion(id, "notes.txt", "text/plain", "alpha\nBETA\ngamma\n");

        mockMvc.perform(get("/api/documents/" + id + "/compare?from=1&to=2")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(true))
                .andExpect(jsonPath("$.comparable").value(true))
                .andExpect(jsonPath("$.identical").value(false))
                .andExpect(jsonPath("$.linesAdded").value(1))
                .andExpect(jsonPath("$.linesRemoved").value(1))
                .andExpect(jsonPath("$.from.versionNumber").value(1))
                .andExpect(jsonPath("$.to.versionNumber").value(2))
                .andExpect(jsonPath("$.lines.length()").value(4))
                .andExpect(jsonPath("$.lines[0].type").value("UNCHANGED"))
                .andExpect(jsonPath("$.lines[0].text").value("alpha"))
                .andExpect(jsonPath("$.lines[3].type").value("UNCHANGED"))
                .andExpect(jsonPath("$.lines[3].text").value("gamma"));
    }

    @Test
    @DisplayName("an appended line is reported as a single addition")
    void comparesAppendedText() throws Exception {
        long id = upload("notes.txt", "text/plain", "one\ntwo\n");
        addVersion(id, "notes.txt", "text/plain", "one\ntwo\nthree\n");

        mockMvc.perform(get("/api/documents/" + id + "/compare?from=1&to=2")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.linesAdded").value(1))
                .andExpect(jsonPath("$.linesRemoved").value(0))
                .andExpect(jsonPath("$.lines[2].type").value("ADDED"))
                .andExpect(jsonPath("$.lines[2].text").value("three"))
                .andExpect(jsonPath("$.lines[2].toLine").value(3))
                .andExpect(jsonPath("$.lines[2].fromLine").doesNotExist());
    }

    @Test
    @DisplayName("comparison works in either direction")
    void comparesInReverse() throws Exception {
        long id = upload("notes.txt", "text/plain", "one\ntwo\n");
        addVersion(id, "notes.txt", "text/plain", "one\ntwo\nthree\n");

        // Newer as 'from': the added line now reads as a removal.
        mockMvc.perform(get("/api/documents/" + id + "/compare?from=2&to=1")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.linesRemoved").value(1))
                .andExpect(jsonPath("$.linesAdded").value(0));
    }

    @Test
    @DisplayName("blank lines inside the text are preserved, not collapsed")
    void preservesInteriorBlankLines() throws Exception {
        long id = upload("notes.txt", "text/plain", "a\n\nb\n");
        addVersion(id, "notes.txt", "text/plain", "a\n\nb\nc\n");

        mockMvc.perform(get("/api/documents/" + id + "/compare?from=1&to=2")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.lines.length()").value(4))
                .andExpect(jsonPath("$.lines[1].text").value(""))
                .andExpect(jsonPath("$.lines[1].type").value("UNCHANGED"));
    }

    @Test
    @DisplayName("Windows line endings are not read as one long line")
    void handlesCarriageReturns() throws Exception {
        long id = upload("notes.txt", "text/plain", "one\r\ntwo\r\n");
        addVersion(id, "notes.txt", "text/plain", "one\r\ntwo\r\nthree\r\n");

        mockMvc.perform(get("/api/documents/" + id + "/compare?from=1&to=2")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.linesAdded").value(1))
                .andExpect(jsonPath("$.lines.length()").value(3));
    }

    // ---------------- the three states ----------------

    @Test
    @DisplayName("identical content is detected by checksum, with no diff produced")
    void identicalVersionsShortCircuit() throws Exception {
        long id = upload("notes.txt", "text/plain", "same\n");
        addVersion(id, "notes.txt", "text/plain", "same\n");

        mockMvc.perform(get("/api/documents/" + id + "/compare?from=1&to=2")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.identical").value(true))
                .andExpect(jsonPath("$.completed").value(true))
                .andExpect(jsonPath("$.lines.length()").value(0))
                .andExpect(jsonPath("$.note").value(
                        "The two versions are byte-for-byte identical."));
    }

    @Test
    @DisplayName("binary content is declined with a reason, not a misleading empty diff")
    void binaryContentIsNotDiffed() throws Exception {
        long id = upload("report.pdf", "application/pdf", "%PDF-1.4 first");
        addVersion(id, "report.pdf", "application/pdf", "%PDF-1.4 second");

        mockMvc.perform(get("/api/documents/" + id + "/compare?from=1&to=2")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.comparable").value(false))
                .andExpect(jsonPath("$.completed").value(false))
                .andExpect(jsonPath("$.identical").value(false))
                .andExpect(jsonPath("$.lines.length()").value(0))
                .andExpect(jsonPath("$.note").exists())
                // Metadata is still returned so the two can be told apart.
                .andExpect(jsonPath("$.from.checksumSha256").exists())
                .andExpect(jsonPath("$.to.checksumSha256").exists());
    }

    // ---------------- access and errors ----------------

    @Test
    @DisplayName("a non-owner employee cannot compare someone else's document -> 404")
    void nonOwnerIsRefused() throws Exception {
        long id = upload("notes.txt", "text/plain", "one\n");
        addVersion(id, "notes.txt", "text/plain", "two\n");

        mockMvc.perform(get("/api/documents/" + id + "/compare?from=1&to=2")
                        .header("Authorization", bearer(otherToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("a manager may compare any document, since review needs it")
    void managerMayCompare() throws Exception {
        long id = upload("notes.txt", "text/plain", "one\n");
        addVersion(id, "notes.txt", "text/plain", "two\n");

        mockMvc.perform(get("/api/documents/" + id + "/compare?from=1&to=2")
                        .header("Authorization", bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(true));
    }

    @Test
    @DisplayName("an unknown version number is 404")
    void unknownVersionIsNotFound() throws Exception {
        long id = upload("notes.txt", "text/plain", "one\n");

        mockMvc.perform(get("/api/documents/" + id + "/compare?from=1&to=99")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("a missing query parameter is 400")
    void missingParameterIsBadRequest() throws Exception {
        long id = upload("notes.txt", "text/plain", "one\n");

        mockMvc.perform(get("/api/documents/" + id + "/compare?from=1")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("comparing without a token is 401")
    void anonymousIsRefused() throws Exception {
        long id = upload("notes.txt", "text/plain", "one\n");

        mockMvc.perform(get("/api/documents/" + id + "/compare?from=1&to=1"))
                .andExpect(status().isUnauthorized());
    }
}
