package com.proofly.controller;

import com.proofly.entity.Role;
import com.proofly.entity.User;
import com.proofly.repository.DocumentRepository;
import com.proofly.repository.DocumentVersionRepository;
import com.proofly.repository.UserRepository;
import com.proofly.security.JwtService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class DocumentControllerIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private DocumentRepository documentRepository;
    @Autowired private DocumentVersionRepository versionRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;

    private String ownerToken;
    private String otherEmployeeToken;
    private String managerToken;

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
        versionRepository.deleteAll();
        documentRepository.deleteAll();
        userRepository.deleteAll();

        ownerToken = jwtService.generateToken(
                persist("Owner", "owner@proofly.test", Role.EMPLOYEE));
        otherEmployeeToken = jwtService.generateToken(
                persist("Other", "other@proofly.test", Role.EMPLOYEE));
        managerToken = jwtService.generateToken(
                persist("Manager", "manager@proofly.test", Role.MANAGER));
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static MockMultipartFile textFile(String filename, String body) {
        return new MockMultipartFile("file", filename, "text/plain",
                body.getBytes(StandardCharsets.UTF_8));
    }

    /** Uploads a document as the owner and returns its id. */
    private long uploadAsOwner() throws Exception {
        MvcResult result = mockMvc.perform(multipart("/api/documents")
                        .file(textFile("policy.txt", "version one body"))
                        .param("title", "Q4 Policy")
                        .param("description", "Quarterly policy document")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currentVersionNo").value(1))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.ownerName").value("Owner"))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    // ---------------- upload ----------------

    @Test
    @DisplayName("an employee uploads a document and gets version 1")
    void uploadCreatesFirstVersion() throws Exception {
        long id = uploadAsOwner();

        mockMvc.perform(get("/api/documents/" + id + "/versions")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].versionNumber").value(1))
                .andExpect(jsonPath("$[0].originalFilename").value("policy.txt"))
                .andExpect(jsonPath("$[0].changeNote").value("Initial upload"))
                .andExpect(jsonPath("$[0].checksumSha256").isNotEmpty());
    }

    @Test
    @DisplayName("upload without a token -> 401")
    void uploadRequiresAuthentication() throws Exception {
        mockMvc.perform(multipart("/api/documents")
                        .file(textFile("policy.txt", "body"))
                        .param("title", "No auth"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("a disallowed extension is rejected -> 415")
    void disallowedExtensionIsRejected() throws Exception {
        mockMvc.perform(multipart("/api/documents")
                        .file(new MockMultipartFile("file", "payload.exe",
                                "application/octet-stream", "MZ".getBytes()))
                        .param("title", "Bad type")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    @DisplayName("an empty file is rejected -> 400")
    void emptyFileIsRejected() throws Exception {
        mockMvc.perform(multipart("/api/documents")
                        .file(new MockMultipartFile("file", "empty.txt",
                                "text/plain", new byte[0]))
                        .param("title", "Empty")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("a path-traversal filename cannot escape storage")
    void pathTraversalFilenameIsNeutralised() throws Exception {
        MvcResult result = mockMvc.perform(multipart("/api/documents")
                        .file(textFile("../../../../etc/passwd.txt", "pwned"))
                        .param("title", "Traversal attempt")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isCreated())
                .andReturn();

        long id = Long.parseLong(result.getResponse().getContentAsString()
                .replaceAll(".*\"id\":(\\d+).*", "$1"));

        // The stored name is ours; the recorded original name has no path left.
        mockMvc.perform(get("/api/documents/" + id + "/versions")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].originalFilename").value("passwd.txt"));
    }

    // ---------------- download ----------------

    @Test
    @DisplayName("download returns the bytes as an attachment")
    void downloadReturnsFile() throws Exception {
        long id = uploadAsOwner();

        MvcResult result = mockMvc.perform(get("/api/documents/" + id + "/download")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andReturn();

        assertThat(result.getResponse().getContentAsString())
                .isEqualTo("version one body");
        assertThat(result.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION))
                .startsWith("attachment;")
                .contains("policy.txt");
    }

    @Test
    @DisplayName("downloading a version that does not exist -> 404")
    void unknownVersionIsNotFound() throws Exception {
        long id = uploadAsOwner();

        mockMvc.perform(get("/api/documents/" + id + "/download?version=99")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isNotFound());
    }

    // ---------------- access control ----------------

    @Test
    @DisplayName("another employee cannot read someone else's document -> 404")
    void otherEmployeeCannotSeeDocument() throws Exception {
        long id = uploadAsOwner();

        mockMvc.perform(get("/api/documents/" + id)
                        .header("Authorization", bearer(otherEmployeeToken)))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/documents/" + id + "/download")
                        .header("Authorization", bearer(otherEmployeeToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("a manager may read any document")
    void managerCanSeeAnyDocument() throws Exception {
        long id = uploadAsOwner();

        mockMvc.perform(get("/api/documents/" + id)
                        .header("Authorization", bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Q4 Policy"));
    }

    @Test
    @DisplayName("an employee's list shows only their own documents")
    void employeeListIsScopedToOwner() throws Exception {
        uploadAsOwner();

        mockMvc.perform(get("/api/documents")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));

        mockMvc.perform(get("/api/documents")
                        .header("Authorization", bearer(otherEmployeeToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    @DisplayName("a manager's list shows every document")
    void managerListShowsAll() throws Exception {
        uploadAsOwner();

        mockMvc.perform(get("/api/documents")
                        .header("Authorization", bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));
    }

    @Test
    @DisplayName("search narrows the listing by title")
    void searchByTitle() throws Exception {
        uploadAsOwner();

        mockMvc.perform(get("/api/documents").param("search", "Q4")
                        .header("Authorization", bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));

        mockMvc.perform(get("/api/documents").param("search", "nothing-matches")
                        .header("Authorization", bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));
    }
}
