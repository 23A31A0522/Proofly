package com.proofly.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SubmitApprovalRequest(
        @NotNull Long documentId,
        @NotNull Long assignedToId,
        @Size(max = 1000) String note
) {}
