package com.proofly.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Document metadata only. Content changes go through a new version. */
public record UpdateDocumentRequest(
        @NotBlank @Size(max = 200) String title,
        @Size(max = 1000) String description
) {}
