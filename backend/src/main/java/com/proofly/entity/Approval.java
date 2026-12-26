package com.proofly.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * One review request for one version of one document.
 *
 * The decision fields are the only mutable state, and only while the status
 * is PENDING. Once decided, the row is the permanent record of who decided
 * what, when, and on which version.
 */
@Entity
@Table(name = "approvals")
public class Approval {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "document_id", nullable = false, updatable = false)
    private Document document;

    /** The exact version under review — not simply "whatever is current". */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "version_id", nullable = false, updatable = false)
    private DocumentVersion version;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requested_by", nullable = false, updatable = false)
    private User requestedBy;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assigned_to", nullable = false, updatable = false)
    private User assignedTo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ApprovalStatus status = ApprovalStatus.PENDING;

    @Column(name = "submission_note", length = 1000, updatable = false)
    private String submissionNote;

    @Column(name = "decision_comments", length = 1000)
    private String decisionComments;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    @Column(updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    public void onCreate() {
        createdAt = LocalDateTime.now();
    }

    public Approval() {}

    public Long getId() { return id; }
    public Document getDocument() { return document; }
    public DocumentVersion getVersion() { return version; }
    public User getRequestedBy() { return requestedBy; }
    public User getAssignedTo() { return assignedTo; }
    public ApprovalStatus getStatus() { return status; }
    public String getSubmissionNote() { return submissionNote; }
    public String getDecisionComments() { return decisionComments; }
    public LocalDateTime getDecidedAt() { return decidedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }

    public void setDocument(Document document) { this.document = document; }
    public void setVersion(DocumentVersion version) { this.version = version; }
    public void setRequestedBy(User requestedBy) { this.requestedBy = requestedBy; }
    public void setAssignedTo(User assignedTo) { this.assignedTo = assignedTo; }
    public void setStatus(ApprovalStatus status) { this.status = status; }
    public void setSubmissionNote(String submissionNote) { this.submissionNote = submissionNote; }
    public void setDecisionComments(String decisionComments) { this.decisionComments = decisionComments; }
    public void setDecidedAt(LocalDateTime decidedAt) { this.decidedAt = decidedAt; }
}
