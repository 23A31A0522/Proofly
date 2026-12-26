package com.proofly.dto.response;

import com.proofly.entity.Document;
import com.proofly.entity.DocumentStatus;

import java.time.LocalDateTime;

public record DocumentResponse(
        Long id,
        String title,
        String description,
        DocumentStatus status,
        int currentVersionNo,
        Long ownerId,
        String ownerName,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static DocumentResponse from(Document document) {
        return new DocumentResponse(
                document.getId(),
                document.getTitle(),
                document.getDescription(),
                document.getStatus(),
                document.getCurrentVersionNo(),
                document.getOwner().getId(),
                document.getOwner().getFullName(),
                document.getCreatedAt(),
                document.getUpdatedAt()
        );
    }
}
