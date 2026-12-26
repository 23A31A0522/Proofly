package com.proofly.controller;

import com.proofly.entity.Role;
import com.proofly.entity.User;
import com.proofly.repository.NotificationRepository;
import com.proofly.repository.UserRepository;
import com.proofly.security.JwtService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Notifications are raised by the approval flow, so they are tested through it. */
class NotificationIntegrationTest extends AbstractIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;

    private User owner;
    private User reviewer;
    private User admin;
    private String ownerToken;
    private String reviewerToken;
    private String adminToken;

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
        owner = persist("Owner", "owner@proofly.test", Role.EMPLOYEE);
        reviewer = persist("Reviewer", "reviewer@proofly.test", Role.MANAGER);
        admin = persist("Admin", "admin@proofly.test", Role.ADMIN);
        ownerToken = jwtService.generateToken(owner);
        reviewerToken = jwtService.generateToken(reviewer);
        adminToken = jwtService.generateToken(admin);
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    /** Uploads a document and returns its id. */
    private long uploadDocument(String title) throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "doc.txt", "text/plain", "hello\nworld\n".getBytes());

        String body = mockMvc.perform(multipart("/api/documents")
                        .file(file)
                        .param("title", title)
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        return com.jayway.jsonpath.JsonPath.parse(body).read("$.id", Integer.class);
    }

    private long submit(long documentId) throws Exception {
        String body = mockMvc.perform(post("/api/approvals")
                        .header("Authorization", bearer(ownerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"documentId\":" + documentId
                                + ",\"assignedToId\":" + reviewer.getId()
                                + ",\"note\":\"please review\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        return com.jayway.jsonpath.JsonPath.parse(body).read("$.id", Integer.class);
    }

    // ---------------- raising ----------------

    @Test
    @DisplayName("submitting notifies the assigned reviewer, not the submitter")
    void submitNotifiesReviewer() throws Exception {
        submit(uploadDocument("Report"));

        mockMvc.perform(get("/api/notifications")
                        .header("Authorization", bearer(reviewerToken)))
                .andExpect(jsonPath("$.content", hasSizeOf(1)))
                .andExpect(jsonPath("$.content[0].type").value("APPROVAL_REQUESTED"))
                .andExpect(jsonPath("$.content[0].read").value(false))
                .andExpect(jsonPath("$.content[0].entityType").value("Document"));

        // The person who did it is not told about their own action.
        mockMvc.perform(get("/api/notifications")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.content", hasSizeOf(0)));
    }

    @Test
    @DisplayName("approving notifies the requester")
    void approvalNotifiesRequester() throws Exception {
        long approvalId = submit(uploadDocument("Report"));

        mockMvc.perform(post("/api/approvals/" + approvalId + "/approve")
                        .header("Authorization", bearer(reviewerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comments\":\"fine\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/notifications")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.content[0].type").value("APPROVAL_GRANTED"));
    }

    @Test
    @DisplayName("rejecting notifies the requester and carries the reason")
    void rejectionNotifiesRequesterWithReason() throws Exception {
        long approvalId = submit(uploadDocument("Report"));

        mockMvc.perform(post("/api/approvals/" + approvalId + "/reject")
                        .header("Authorization", bearer(reviewerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comments\":\"figures are wrong\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/notifications")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.content[0].type").value("APPROVAL_REJECTED"))
                .andExpect(jsonPath("$.content[0].message",
                        org.hamcrest.Matchers.containsString("figures are wrong")));
    }

    @Test
    @DisplayName("a long rejection comment is truncated, not left to break the insert")
    void longCommentIsTruncated() throws Exception {
        long approvalId = submit(uploadDocument("Report"));

        String longComment = "x".repeat(1000);
        mockMvc.perform(post("/api/approvals/" + approvalId + "/reject")
                        .header("Authorization", bearer(reviewerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comments\":\"" + longComment + "\"}"))
                .andExpect(status().isOk());

        String message = notificationRepository
                .findByRecipientIdOrderByCreatedAtDesc(owner.getId(),
                        org.springframework.data.domain.PageRequest.of(0, 1))
                .getContent().get(0).getMessage();

        assertThat(message).hasSizeLessThanOrEqualTo(500);
        assertThat(message).endsWith("\u2026");
    }

    // ---------------- reading ----------------

    @Test
    @DisplayName("the unread count reflects what has been read")
    void unreadCountTracksReads() throws Exception {
        submit(uploadDocument("Report"));

        mockMvc.perform(get("/api/notifications/unread-count")
                        .header("Authorization", bearer(reviewerToken)))
                .andExpect(jsonPath("$.count").value(1));

        String body = mockMvc.perform(get("/api/notifications")
                        .header("Authorization", bearer(reviewerToken)))
                .andReturn().getResponse().getContentAsString();
        int id = com.jayway.jsonpath.JsonPath.parse(body)
                .read("$.content[0].id", Integer.class);

        mockMvc.perform(patch("/api/notifications/" + id + "/read")
                        .header("Authorization", bearer(reviewerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true))
                .andExpect(jsonPath("$.readAt").isNotEmpty());

        mockMvc.perform(get("/api/notifications/unread-count")
                        .header("Authorization", bearer(reviewerToken)))
                .andExpect(jsonPath("$.count").value(0));
    }

    @Test
    @DisplayName("unreadOnly hides what has been read")
    void unreadOnlyFilters() throws Exception {
        submit(uploadDocument("Report"));

        mockMvc.perform(post("/api/notifications/read-all")
                        .header("Authorization", bearer(reviewerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updated").value(1));

        mockMvc.perform(get("/api/notifications?unreadOnly=true")
                        .header("Authorization", bearer(reviewerToken)))
                .andExpect(jsonPath("$.content", hasSizeOf(0)));

        mockMvc.perform(get("/api/notifications")
                        .header("Authorization", bearer(reviewerToken)))
                .andExpect(jsonPath("$.content", hasSizeOf(1)));
    }

    @Test
    @DisplayName("marking read twice keeps the first timestamp")
    void rereadingKeepsTimestamp() throws Exception {
        submit(uploadDocument("Report"));

        String body = mockMvc.perform(get("/api/notifications")
                        .header("Authorization", bearer(reviewerToken)))
                .andReturn().getResponse().getContentAsString();
        int id = com.jayway.jsonpath.JsonPath.parse(body)
                .read("$.content[0].id", Integer.class);

        String first = mockMvc.perform(patch("/api/notifications/" + id + "/read")
                        .header("Authorization", bearer(reviewerToken)))
                .andReturn().getResponse().getContentAsString();
        String second = mockMvc.perform(patch("/api/notifications/" + id + "/read")
                        .header("Authorization", bearer(reviewerToken)))
                .andReturn().getResponse().getContentAsString();

        assertThat(com.jayway.jsonpath.JsonPath.parse(first).read("$.readAt").toString())
                .isEqualTo(com.jayway.jsonpath.JsonPath.parse(second)
                        .read("$.readAt").toString());
    }

    // ---------------- isolation ----------------

    @Test
    @DisplayName("one user cannot read another's notification, not even an admin")
    void notificationsArePrivate() throws Exception {
        submit(uploadDocument("Report"));

        String body = mockMvc.perform(get("/api/notifications")
                        .header("Authorization", bearer(reviewerToken)))
                .andReturn().getResponse().getContentAsString();
        int id = com.jayway.jsonpath.JsonPath.parse(body)
                .read("$.content[0].id", Integer.class);

        // 404 rather than 403, so ids stay non-enumerable.
        mockMvc.perform(patch("/api/notifications/" + id + "/read")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/api/notifications/" + id + "/read")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/notifications")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(jsonPath("$.content", hasSizeOf(0)));
    }

    @Test
    @DisplayName("read-all touches only the caller's own rows")
    void readAllIsScopedToCaller() throws Exception {
        submit(uploadDocument("Report"));

        mockMvc.perform(post("/api/notifications/read-all")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.updated").value(0));

        mockMvc.perform(get("/api/notifications/unread-count")
                        .header("Authorization", bearer(reviewerToken)))
                .andExpect(jsonPath("$.count").value(1));
    }

    @Test
    @DisplayName("notifications require a token")
    void notificationsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/notifications/unread-count"))
                .andExpect(status().isUnauthorized());
    }

    private static org.hamcrest.Matcher<java.util.Collection<?>> hasSizeOf(int size) {
        return org.hamcrest.Matchers.hasSize(size);
    }
}
