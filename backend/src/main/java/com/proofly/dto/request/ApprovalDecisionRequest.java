package com.proofly.dto.request;

import jakarta.validation.constraints.Size;

/** Comments are optional on approval, but a rejection must explain itself. */
public record ApprovalDecisionRequest(
        @Size(max = 1000) String comments
) {}
