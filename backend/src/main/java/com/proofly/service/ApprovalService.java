package com.proofly.service;

import com.proofly.dto.response.ApprovalResponse;
import com.proofly.entity.*;
import com.proofly.repository.ApprovalRepository;
import com.proofly.repository.DocumentRepository;
import com.proofly.repository.DocumentVersionRepository;
import com.proofly.repository.UserRepository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class ApprovalService {

    private final ApprovalRepository approvalRepository;
    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository versionRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;
    private final NotificationService notificationService;

    public ApprovalService(ApprovalRepository approvalRepository,
                           DocumentRepository documentRepository,
                           DocumentVersionRepository versionRepository,
                           UserRepository userRepository,
                           AuditService auditService,
                           NotificationService notificationService) {
        this.approvalRepository = approvalRepository;
        this.documentRepository = documentRepository;
        this.versionRepository = versionRepository;
        this.userRepository = userRepository;
        this.auditService = auditService;
        this.notificationService = notificationService;
    }

    /**
     * Submits the document's current version for review.
     *
     * The document moves to PENDING_APPROVAL, which (per DocumentService's
     * status rules) freezes its content — the reviewer is guaranteed that the
     * bytes cannot change under them while they decide.
     */
    @Transactional
    public ApprovalResponse submit(Long documentId, Long assignedToId,
                                   String note, User requester) {

        Document document = documentRepository.findById(documentId)
                .orElseThrow(() -> notFound("Document not found: " + documentId));

        // Same rule as editing: non-owners must not learn the id exists.
        if (requester.getRole() != Role.ADMIN
                && !document.getOwner().getId().equals(requester.getId())) {
            throw notFound("Document not found: " + documentId);
        }

        if (document.getStatus() != DocumentStatus.DRAFT
                && document.getStatus() != DocumentStatus.REJECTED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Document is " + document.getStatus()
                            + " and cannot be submitted for approval");
        }

        if (approvalRepository.existsByDocumentIdAndStatus(
                documentId, ApprovalStatus.PENDING)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This document already has a pending approval request");
        }

        User reviewer = userRepository.findById(assignedToId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Assigned reviewer not found: " + assignedToId));

        if (!reviewer.isActive()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Assigned reviewer is deactivated");
        }

        // Only managers and admins may review. Checked server-side, because a
        // client could otherwise assign a colleague and approve its own work.
        if (reviewer.getRole() != Role.MANAGER && reviewer.getRole() != Role.ADMIN) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Approvals may only be assigned to a MANAGER or ADMIN");
        }

        if (reviewer.getId().equals(requester.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "You cannot assign an approval to yourself");
        }

        DocumentVersion version = versionRepository
                .findByDocumentIdAndVersionNumber(documentId, document.getCurrentVersionNo())
                .orElseThrow(() -> notFound(
                        "Current version missing for document " + documentId));

        Approval approval = new Approval();
        approval.setDocument(document);
        approval.setVersion(version);
        approval.setRequestedBy(requester);
        approval.setAssignedTo(reviewer);
        approval.setStatus(ApprovalStatus.PENDING);
        approval.setSubmissionNote(note);
        approvalRepository.save(approval);

        document.setStatus(DocumentStatus.PENDING_APPROVAL);
        documentRepository.save(document);

        auditService.record(AuditAction.APPROVAL_REQUESTED, "Document", documentId,
                "Version " + version.getVersionNumber() + " sent to "
                        + reviewer.getEmail(), requester);

        notificationService.notify(reviewer, requester,
                NotificationType.APPROVAL_REQUESTED,
                requester.getFullName() + " asked you to review \""
                        + document.getTitle() + "\" (version "
                        + version.getVersionNumber() + ")",
                "Document", documentId);

        return ApprovalResponse.from(approval);
    }

    @Transactional
    public ApprovalResponse decide(Long approvalId, boolean approved,
                                   String comments, User decider) {

        Approval approval = approvalRepository.findById(approvalId)
                .orElseThrow(() -> notFound("Approval not found: " + approvalId));

        // Only the assigned reviewer may decide. An admin may act as a
        // fallback, but no other manager can poach someone else's review.
        boolean isAssignee = approval.getAssignedTo().getId().equals(decider.getId());
        if (!isAssignee && decider.getRole() != Role.ADMIN) {
            throw notFound("Approval not found: " + approvalId);
        }

        if (approval.getStatus() != ApprovalStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Approval was already " + approval.getStatus()
                            + " and cannot be decided again");
        }

        // A decision must not resurrect a retired document. Archiving is blocked
        // while a review is open, so reaching this state means the document was
        // archived some other way -- and an approval would silently move it back
        // to APPROVED, undoing that.
        if (approval.getDocument().getStatus() == DocumentStatus.ARCHIVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Document has been archived and its review can no longer be decided");
        }

        if (!approved && (comments == null || comments.isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A rejection must include comments explaining why");
        }

        approval.setStatus(approved ? ApprovalStatus.APPROVED : ApprovalStatus.REJECTED);
        approval.setDecisionComments(comments);
        approval.setDecidedAt(LocalDateTime.now());
        approvalRepository.save(approval);

        // A rejected document returns to an editable state so the owner can
        // revise it; an approved one stays frozen.
        Document document = approval.getDocument();
        document.setStatus(approved ? DocumentStatus.APPROVED : DocumentStatus.REJECTED);
        documentRepository.save(document);

        auditService.record(
                approved ? AuditAction.APPROVAL_GRANTED : AuditAction.APPROVAL_REJECTED,
                "Document", document.getId(),
                "Version " + approval.getVersion().getVersionNumber()
                        + (comments == null || comments.isBlank() ? "" : ": " + comments),
                decider);

        // The requester is told, not the document owner: whoever asked for the
        // review is the one waiting on the answer.
        notificationService.notify(approval.getRequestedBy(), decider,
                approved ? NotificationType.APPROVAL_GRANTED
                         : NotificationType.APPROVAL_REJECTED,
                decider.getFullName() + (approved ? " approved \"" : " rejected \"")
                        + document.getTitle() + "\" (version "
                        + approval.getVersion().getVersionNumber() + ")"
                        + (approved || comments == null || comments.isBlank()
                           ? "" : ": " + comments),
                "Document", document.getId());

        return ApprovalResponse.from(approval);
    }

    @Transactional(readOnly = true)
    public Page<ApprovalResponse> list(User user, ApprovalStatus status,
                                       Pageable pageable) {
        Long assigneeId = null;
        Long requesterId = null;

        switch (user.getRole()) {
            // A manager's list is their review queue.
            case MANAGER -> assigneeId = user.getId();
            // An employee sees what they submitted.
            case EMPLOYEE -> requesterId = user.getId();
            // An admin oversees everything.
            case ADMIN -> { }
        }

        return approvalRepository.search(assigneeId, requesterId, status, pageable)
                .map(ApprovalResponse::from);
    }

    @Transactional(readOnly = true)
    public ApprovalResponse getById(Long approvalId, User user) {
        Approval approval = approvalRepository.findById(approvalId)
                .orElseThrow(() -> notFound("Approval not found: " + approvalId));
        requireVisibility(approval, user);
        return ApprovalResponse.from(approval);
    }

    @Transactional(readOnly = true)
    public List<ApprovalResponse> historyFor(Long documentId, User user) {
        Document document = documentRepository.findById(documentId)
                .orElseThrow(() -> notFound("Document not found: " + documentId));

        boolean maySee = user.getRole() == Role.ADMIN
                || user.getRole() == Role.MANAGER
                || document.getOwner().getId().equals(user.getId());

        if (!maySee) {
            throw notFound("Document not found: " + documentId);
        }

        return approvalRepository.findByDocumentIdOrderByCreatedAtDesc(documentId)
                .stream()
                .map(ApprovalResponse::from)
                .toList();
    }

    private static void requireVisibility(Approval approval, User user) {
        if (user.getRole() == Role.ADMIN) {
            return;
        }
        boolean involved = approval.getAssignedTo().getId().equals(user.getId())
                || approval.getRequestedBy().getId().equals(user.getId());
        if (!involved) {
            throw notFound("Approval not found: " + approval.getId());
        }
    }

    private static ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }
}
