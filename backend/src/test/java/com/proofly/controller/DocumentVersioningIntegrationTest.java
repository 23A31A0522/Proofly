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
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Version history, restore, edit and archive. */
@SpringBootTest
@AutoConfigureMockMvc
class DocumentVersioningIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private DocumentRepository documentRepository;
    @Autowired private DocumentVersionRepository versionRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;

    private String ownerToken;
    private String otherToken;
    private String managerToken;
    private long documentId;

    private User persist(String name, String email, Role role) {
        User user = new User();
        user.setFullName(name);
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode("TestPass123"));
        user.setRole(role);
        user.setActive(true);
        return userRepository.save(user);
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static MockMultipartFile file(String name, String body) {
        return new MockMultipartFile("file", name, "text/plain",
                body.getBytes(StandardCharsets.UTF_8));
    }

    @BeforeEach
    void setUp() throws Exception {
        versionRepository.deleteAll();
        documentRepository.deleteAll();
        userRepository.deleteAll();

        ownerToken = jwtService.generateToken(
                persist("Owner", "owner@proofly.test", Role.EMPLOYEE));
        otherToken = jwtService.generateToken(
                persist("Other", "other@proofly.test", Role.EMPLOYEE));
        managerToken = jwtService.generateToken(
                persist("Manager", "manager@proofly.test", Role.MANAGER));

        MvcResult result = mockMvc.perform(multipart("/api/documents")
                        .file(file("policy.txt", "ONE"))
                        .param("title", "Policy")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isCreated())
                .andReturn();

        documentId = Long.parseLong(result.getResponse().getContentAsString()
                .replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    private void addVersion(String body, String note) throws Exception {
        mockMvc.perform(multipart("/api/documents/" + documentId + "/versions")
                        .file(file("policy.txt", body))
                        .param("changeNote", note)
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isCreated());
    }

    private String downloadVersion(Integer version) throws Exception {
        String url = "/api/documents/" + documentId + "/download"
                + (version == null ? "" : "?version=" + version);
        return mockMvc.perform(get(url).header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    // ---------------- adding versions ----------------

    @Test
    @DisplayName("adding versions increments the number and moves current")
    void addingVersionsAdvancesCurrent() throws Exception {
        addVersion("TWO", "second draft");

        mockMvc.perform(get("/api/documents/" + documentId)
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentVersionNo").value(2));

        mockMvc.perform(get("/api/documents/" + documentId + "/versions")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].versionNumber").value(2))
                .andExpect(jsonPath("$[0].changeNote").value("second draft"));
    }

    @Test
    @DisplayName("previous versions remain downloadable and unchanged")
    void earlierVersionsSurvive() throws Exception {
        addVersion("TWO", "second");
        addVersion("THREE", "third");

        assertThat(downloadVersion(1)).isEqualTo("ONE");
        assertThat(downloadVersion(2)).isEqualTo("TWO");
        assertThat(downloadVersion(3)).isEqualTo("THREE");
        assertThat(downloadVersion(null)).isEqualTo("THREE");
    }

    @Test
    @DisplayName("a non-owner cannot add a version -> 404")
    void nonOwnerCannotAddVersion() throws Exception {
        mockMvc.perform(multipart("/api/documents/" + documentId + "/versions")
                        .file(file("policy.txt", "HACK"))
                        .header("Authorization", bearer(otherToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("a manager may read but not add a version -> 404")
    void managerCannotAddVersion() throws Exception {
        mockMvc.perform(get("/api/documents/" + documentId)
                        .header("Authorization", bearer(managerToken)))
                .andExpect(status().isOk());

        mockMvc.perform(multipart("/api/documents/" + documentId + "/versions")
                        .file(file("policy.txt", "MANAGER EDIT"))
                        .header("Authorization", bearer(managerToken)))
                .andExpect(status().isNotFound());
    }

    // ---------------- restore ----------------

    @Test
    @DisplayName("restoring v1 appends it as a new version, keeping history")
    void restoreAppendsRatherThanRewinds() throws Exception {
        addVersion("TWO", "second");
        addVersion("THREE", "third");

        mockMvc.perform(post("/api/documents/" + documentId + "/versions/1/restore")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.versionNumber").value(4))
                .andExpect(jsonPath("$.changeNote").value("Restored from version 1"));

        // v4 carries v1's content...
        assertThat(downloadVersion(4)).isEqualTo("ONE");
        assertThat(downloadVersion(null)).isEqualTo("ONE");

        // ...and nothing earlier was destroyed.
        assertThat(downloadVersion(1)).isEqualTo("ONE");
        assertThat(downloadVersion(2)).isEqualTo("TWO");
        assertThat(downloadVersion(3)).isEqualTo("THREE");

        mockMvc.perform(get("/api/documents/" + documentId + "/versions")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.length()").value(4));
    }

    @Test
    @DisplayName("restoring the current version -> 409")
    void restoringCurrentIsRejected() throws Exception {
        addVersion("TWO", "second");

        mockMvc.perform(post("/api/documents/" + documentId + "/versions/2/restore")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("restoring a version that does not exist -> 404")
    void restoringUnknownVersion() throws Exception {
        mockMvc.perform(post("/api/documents/" + documentId + "/versions/42/restore")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("a restored version gets its own file, independent of the source")
    void restoredVersionOwnsItsFile() throws Exception {
        addVersion("TWO", "second");

        mockMvc.perform(post("/api/documents/" + documentId + "/versions/1/restore")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isCreated());

        var versions = versionRepository
                .findByDocumentIdOrderByVersionNumberDesc(documentId);

        String restoredFile = versions.get(0).getStoredFilename();
        String sourceFile = versions.get(2).getStoredFilename();

        assertThat(restoredFile).isNotEqualTo(sourceFile);
        assertThat(versions.get(0).getChecksumSha256())
                .isEqualTo(versions.get(2).getChecksumSha256());
    }

    // ---------------- edit and archive ----------------

    @Test
    @DisplayName("owner edits title and description")
    void ownerCanEditMetadata() throws Exception {
        mockMvc.perform(put("/api/documents/" + documentId)
                        .header("Authorization", bearer(ownerToken))
                        .contentType("application/json")
                        .content("{\"title\":\"Renamed Policy\",\"description\":\"Updated\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Renamed Policy"));
    }

    @Test
    @DisplayName("archiving blocks further versions -> 409")
    void archivedDocumentRejectsNewVersions() throws Exception {
        mockMvc.perform(patch("/api/documents/" + documentId + "/archive")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));

        mockMvc.perform(multipart("/api/documents/" + documentId + "/versions")
                        .file(file("policy.txt", "FOUR"))
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("archived documents are still readable and downloadable")
    void archivedDocumentStaysReadable() throws Exception {
        mockMvc.perform(patch("/api/documents/" + documentId + "/archive")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk());

        assertThat(downloadVersion(1)).isEqualTo("ONE");
    }
}
