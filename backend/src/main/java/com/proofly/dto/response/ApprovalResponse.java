package com.proofly.dto.response;

import com.proofly.entity.Approval;
import com.proofly.entity.ApprovalStatus;

import java.time.LocalDateTime;

public record ApprovalResponse(
        Long id,
        Long documentId,
        String documentTitle,
        Long versionId,
        int versionNumber,
        ApprovalStatus status,
        Long requestedById,
        String requestedByName,
        Long assignedToId,
        String assignedToName,
        String submissionNote,
        String decisionComments,
        LocalDateTime decidedAt,
        LocalDateTime createdAt
) {
    public static ApprovalResponse from(Approval approval) {
        return new ApprovalResponse(
                approval.getId(),
                approval.getDocument().getId(),
                approval.getDocument().getTitle(),
                approval.getVersion().getId(),
                approval.getVersion().getVersionNumber(),
                approval.getStatus(),
                approval.getRequestedBy().getId(),
                approval.getRequestedBy().getFullName(),
                approval.getAssignedTo().getId(),
                approval.getAssignedTo().getFullName(),
                approval.getSubmissionNote(),
                approval.getDecisionComments(),
                approval.getDecidedAt(),
                approval.getCreatedAt()
        );
    }
}
