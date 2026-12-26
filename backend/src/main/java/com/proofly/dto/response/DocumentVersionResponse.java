package com.proofly.dto.response;

import com.proofly.entity.DocumentVersion;

import java.time.LocalDateTime;

/** A version's metadata. The stored filename is never exposed. */
public record DocumentVersionResponse(
        Long id,
        int versionNumber,
        String originalFilename,
        String contentType,
        long fileSize,
        String checksumSha256,
        String changeNote,
        Long createdById,
        String createdByName,
        LocalDateTime createdAt
) {
    public static DocumentVersionResponse from(DocumentVersion version) {
        return new DocumentVersionResponse(
                version.getId(),
                version.getVersionNumber(),
                version.getOriginalFilename(),
                version.getContentType(),
                version.getFileSize(),
                version.getChecksumSha256(),
                version.getChangeNote(),
                version.getCreatedBy().getId(),
                version.getCreatedBy().getFullName(),
                version.getCreatedAt()
        );
    }
}
