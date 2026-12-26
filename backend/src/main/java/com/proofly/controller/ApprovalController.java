package com.proofly.controller;

import com.proofly.dto.request.ApprovalDecisionRequest;
import com.proofly.dto.request.SubmitApprovalRequest;
import com.proofly.dto.response.ApprovalResponse;
import com.proofly.entity.ApprovalStatus;
import com.proofly.entity.User;
import com.proofly.service.ApprovalService;

import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/approvals")
public class ApprovalController {

    private final ApprovalService approvalService;

    public ApprovalController(ApprovalService approvalService) {
        this.approvalService = approvalService;
    }

    /** Submits a document's current version for review. Owner (or admin) only. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApprovalResponse submit(@Valid @RequestBody SubmitApprovalRequest request,
                                   @AuthenticationPrincipal User user) {
        return approvalService.submit(request.documentId(), request.assignedToId(),
                request.note(), user);
    }

    /**
     * Scoped by role: a manager sees their review queue, an employee sees
     * what they submitted, an admin sees everything.
     */
    @GetMapping
    public Page<ApprovalResponse> list(
            @RequestParam(required = false) ApprovalStatus status,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable,
            @AuthenticationPrincipal User user) {

        return approvalService.list(user, status, pageable);
    }

    @GetMapping("/{id}")
    public ApprovalResponse getById(@PathVariable Long id,
                                    @AuthenticationPrincipal User user) {
        return approvalService.getById(id, user);
    }

    @PostMapping("/{id}/approve")
    public ApprovalResponse approve(@PathVariable Long id,
                                    @Valid @RequestBody(required = false)
                                    ApprovalDecisionRequest request,
                                    @AuthenticationPrincipal User user) {
        String comments = request == null ? null : request.comments();
        return approvalService.decide(id, true, comments, user);
    }

    @PostMapping("/{id}/reject")
    public ApprovalResponse reject(@PathVariable Long id,
                                   @Valid @RequestBody ApprovalDecisionRequest request,
                                   @AuthenticationPrincipal User user) {
        return approvalService.decide(id, false, request.comments(), user);
    }

    /** Full approval history for a document, newest first. */
    @GetMapping("/document/{documentId}")
    public List<ApprovalResponse> historyFor(@PathVariable Long documentId,
                                             @AuthenticationPrincipal User user) {
        return approvalService.historyFor(documentId, user);
    }
}
