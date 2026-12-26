package com.proofly.controller;

import com.proofly.entity.Document;
import com.proofly.entity.DocumentStatus;
import com.proofly.entity.Role;
import com.proofly.entity.User;
import com.proofly.repository.*;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** The submit -> review -> approve/reject lifecycle. */
class ApprovalWorkflowIntegrationTest extends AbstractIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private DocumentRepository documentRepository;
    @Autowired private DocumentVersionRepository versionRepository;
    @Autowired private ApprovalRepository approvalRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;

    private User owner, manager, otherManager, admin, colleague;
    private String ownerToken, managerToken, otherManagerToken, adminToken, colleagueToken;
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

    private static String bearer(String token) { return "Bearer " + token; }

    @BeforeEach
    void setUp() throws Exception {

        owner = persist("Owner", "owner@proofly.test", Role.EMPLOYEE);
        colleague = persist("Colleague", "colleague@proofly.test", Role.EMPLOYEE);
        manager = persist("Manager", "manager@proofly.test", Role.MANAGER);
        otherManager = persist("Other Manager", "other.manager@proofly.test", Role.MANAGER);
        admin = persist("Admin", "admin@proofly.test", Role.ADMIN);

        ownerToken = jwtService.generateToken(owner);
        colleagueToken = jwtService.generateToken(colleague);
        managerToken = jwtService.generateToken(manager);
        otherManagerToken = jwtService.generateToken(otherManager);
        adminToken = jwtService.generateToken(admin);

        MvcResult result = mockMvc.perform(multipart("/api/documents")
                        .file(new MockMultipartFile("file", "policy.txt", "text/plain",
                                "content".getBytes(StandardCharsets.UTF_8)))
                        .param("title", "Policy")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isCreated())
                .andReturn();

        documentId = Long.parseLong(result.getResponse().getContentAsString()
                .replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    private long submit(long reviewerId, String token) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/approvals")
                        .header("Authorization", bearer(token))
                        .contentType("application/json")
                        .content("{\"documentId\":" + documentId
                                + ",\"assignedToId\":" + reviewerId
                                + ",\"note\":\"Please review\"}"))
                .andExpect(status().isCreated())
                .andReturn();

        return Long.parseLong(result.getResponse().getContentAsString()
                .replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    // ---------------- submission ----------------

    @Test
    @DisplayName("submitting freezes the document as PENDING_APPROVAL")
    void submitMovesDocumentToPending() throws Exception {
        submit(manager.getId(), ownerToken);

        mockMvc.perform(get("/api/documents/" + documentId)
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));
    }

    @Test
    @DisplayName("a pending document refuses new versions -> 409")
    void pendingDocumentIsFrozen() throws Exception {
        submit(manager.getId(), ownerToken);

        mockMvc.perform(multipart("/api/documents/" + documentId + "/versions")
                        .file(new MockMultipartFile("file", "policy.txt", "text/plain",
                                "sneaky".getBytes(StandardCharsets.UTF_8)))
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("a second pending request is refused -> 409")
    void onlyOnePendingRequest() throws Exception {
        submit(manager.getId(), ownerToken);

        mockMvc.perform(post("/api/approvals")
                        .header("Authorization", bearer(ownerToken))
                        .contentType("application/json")
                        .content("{\"documentId\":" + documentId
                                + ",\"assignedToId\":" + otherManager.getId() + "}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("assigning an EMPLOYEE as reviewer is refused -> 400")
    void reviewerMustBeManagerOrAdmin() throws Exception {
        mockMvc.perform(post("/api/approvals")
                        .header("Authorization", bearer(ownerToken))
                        .contentType("application/json")
                        .content("{\"documentId\":" + documentId
                                + ",\"assignedToId\":" + colleague.getId() + "}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("a non-owner cannot submit someone else's document -> 404")
    void nonOwnerCannotSubmit() throws Exception {
        mockMvc.perform(post("/api/approvals")
                        .header("Authorization", bearer(colleagueToken))
                        .contentType("application/json")
                        .content("{\"documentId\":" + documentId
                                + ",\"assignedToId\":" + manager.getId() + "}"))
                .andExpect(status().isNotFound());
    }

    // ---------------- decisions ----------------

    @Test
    @DisplayName("the assigned manager approves; document becomes APPROVED")
    void assignedManagerApproves() throws Exception {
        long approvalId = submit(manager.getId(), ownerToken);

        mockMvc.perform(post("/api/approvals/" + approvalId + "/approve")
                        .header("Authorization", bearer(managerToken))
                        .contentType("application/json")
                        .content("{\"comments\":\"Looks good\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.decidedAt").isNotEmpty())
                .andExpect(jsonPath("$.versionNumber").value(1));

        mockMvc.perform(get("/api/documents/" + documentId)
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    @DisplayName("rejection returns the document to REJECTED so it can be revised")
    void rejectionReopensDocument() throws Exception {
        long approvalId = submit(manager.getId(), ownerToken);

        mockMvc.perform(post("/api/approvals/" + approvalId + "/reject")
                        .header("Authorization", bearer(managerToken))
                        .contentType("application/json")
                        .content("{\"comments\":\"Section 3 is wrong\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.decisionComments").value("Section 3 is wrong"));

        mockMvc.perform(get("/api/documents/" + documentId)
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.status").value("REJECTED"));

        // and the owner can now upload a revision
        mockMvc.perform(multipart("/api/documents/" + documentId + "/versions")
                        .file(new MockMultipartFile("file", "policy.txt", "text/plain",
                                "revised".getBytes(StandardCharsets.UTF_8)))
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("a rejection without comments is refused -> 400")
    void rejectionRequiresComments() throws Exception {
        long approvalId = submit(manager.getId(), ownerToken);

        mockMvc.perform(post("/api/approvals/" + approvalId + "/reject")
                        .header("Authorization", bearer(managerToken))
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("a manager who is not the assignee cannot decide -> 404")
    void unassignedManagerCannotDecide() throws Exception {
        long approvalId = submit(manager.getId(), ownerToken);

        mockMvc.perform(post("/api/approvals/" + approvalId + "/approve")
                        .header("Authorization", bearer(otherManagerToken))
                        .contentType("application/json")
                        .content("{\"comments\":\"me too\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("the submitting employee cannot approve their own document -> 404")
    void ownerCannotApproveOwnWork() throws Exception {
        long approvalId = submit(manager.getId(), ownerToken);

        mockMvc.perform(post("/api/approvals/" + approvalId + "/approve")
                        .header("Authorization", bearer(ownerToken))
                        .contentType("application/json")
                        .content("{\"comments\":\"self approve\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("deciding twice is refused -> 409")
    void cannotDecideTwice() throws Exception {
        long approvalId = submit(manager.getId(), ownerToken);

        mockMvc.perform(post("/api/approvals/" + approvalId + "/approve")
                        .header("Authorization", bearer(managerToken))
                        .contentType("application/json")
                        .content("{\"comments\":\"ok\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/approvals/" + approvalId + "/reject")
                        .header("Authorization", bearer(managerToken))
                        .contentType("application/json")
                        .content("{\"comments\":\"changed my mind\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("an admin may decide as a fallback")
    void adminCanDecide() throws Exception {
        long approvalId = submit(manager.getId(), ownerToken);

        mockMvc.perform(post("/api/approvals/" + approvalId + "/approve")
                        .header("Authorization", bearer(adminToken))
                        .contentType("application/json")
                        .content("{\"comments\":\"admin override\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    // ---------------- queues and history ----------------

    @Test
    @DisplayName("a manager's queue holds only approvals assigned to them")
    void managerQueueIsScoped() throws Exception {
        submit(manager.getId(), ownerToken);

        mockMvc.perform(get("/api/approvals")
                        .header("Authorization", bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));

        mockMvc.perform(get("/api/approvals")
                        .header("Authorization", bearer(otherManagerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    @DisplayName("an employee's list holds only what they submitted")
    void employeeSeesOwnSubmissions() throws Exception {
        submit(manager.getId(), ownerToken);

        mockMvc.perform(get("/api/approvals")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.content.length()").value(1));

        mockMvc.perform(get("/api/approvals")
                        .header("Authorization", bearer(colleagueToken)))
                .andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    @DisplayName("approval history survives a reject-revise-resubmit cycle")
    void historyAccumulates() throws Exception {
        long first = submit(manager.getId(), ownerToken);

        mockMvc.perform(post("/api/approvals/" + first + "/reject")
                        .header("Authorization", bearer(managerToken))
                        .contentType("application/json")
                        .content("{\"comments\":\"needs work\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(multipart("/api/documents/" + documentId + "/versions")
                        .file(new MockMultipartFile("file", "policy.txt", "text/plain",
                                "v2".getBytes(StandardCharsets.UTF_8)))
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isCreated());

        long second = submit(manager.getId(), ownerToken);

        mockMvc.perform(post("/api/approvals/" + second + "/approve")
                        .header("Authorization", bearer(managerToken))
                        .contentType("application/json")
                        .content("{\"comments\":\"better\"}"))
                .andExpect(status().isOk());

        // Both decisions are retained, each against its own version.
        mockMvc.perform(get("/api/approvals/document/" + documentId)
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].versionNumber").value(2))
                .andExpect(jsonPath("$[0].status").value("APPROVED"))
                .andExpect(jsonPath("$[1].versionNumber").value(1))
                .andExpect(jsonPath("$[1].status").value("REJECTED"));
    }

    // ---------------- archiving interacts with review ----------------

    /*
     * Archiving and reviewing are two ways to end a document's life, and they
     * were not aware of each other. An owner could archive a document that was
     * out for review: the request stayed PENDING in the reviewer's queue, and
     * when they decided it the document came back from ARCHIVED to APPROVED.
     * Retiring a document could be silently undone by someone else acting on a
     * stale queue entry.
     */

    @Test
    @DisplayName("a document out for review cannot be archived")
    void archivingIsRefusedWhileUnderReview() throws Exception {
        submit(manager.getId(), ownerToken);

        mockMvc.perform(patch("/api/documents/" + documentId + "/archive")
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/documents/" + documentId)
                        .header("Authorization", bearer(ownerToken)))
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));
    }

    @Test
    @DisplayName("an admin cannot archive a document out for review either")
    void adminCannotArchiveWhileUnderReview() throws Exception {
        submit(manager.getId(), ownerToken);

        mockMvc.perform(patch("/api/documents/" + documentId + "/archive")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("a decision cannot resurrect an archived document")
    void decidingAnArchivedDocumentIsRefused() throws Exception {
        long approvalId = submit(manager.getId(), ownerToken);

        // Reach the same state the other way: reject, which frees the document,
        // then archive it, then try to act on a second pending request.
        mockMvc.perform(post("/api/approvals/" + approvalId + "/reject")
                        .header("Authorization", bearer(managerToken))
                        .contentType("application/json")
                        .content("{\"comments\":\"needs work\"}"))
                .andExpect(status().isOk());

        long second = submit(manager.getId(), ownerToken);

        // An admin archives it out from under the reviewer by going through the
        // database, which is the only way now that the guard above exists.
        Document document = documentRepository.findById(documentId).orElseThrow();
        document.setStatus(DocumentStatus.ARCHIVED);
        documentRepository.save(document);

        mockMvc.perform(post("/api/approvals/" + second + "/approve")
                        .header("Authorization", bearer(managerToken))
                        .contentType("application/json")
                        .content("{\"comments\":\"looks fine\"}"))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/documents/" + documentId)
                        .header("Authorization", bearer(adminToken)))
                .andExpect(jsonPath("$.status").value("ARCHIVED"));
    }
}
