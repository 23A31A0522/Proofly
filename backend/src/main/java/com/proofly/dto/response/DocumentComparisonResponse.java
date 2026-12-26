package com.proofly.dto.response;

import com.proofly.diff.DiffLine;
import com.proofly.entity.DocumentVersion;

import java.time.LocalDateTime;
import java.util.List;

/**
 * The result of comparing two versions.
 *
 * Three separate booleans, because three different things can be true:
 *   identical  - the bytes match exactly (checksums are equal)
 *   comparable - the content is text, so a line diff is meaningful at all
 *   completed  - the diff actually ran, rather than being declined for size
 *
 * When a diff did not run, {@code note} says why rather than returning an
 * empty list that looks like "no changes".
 */
public record DocumentComparisonResponse(
        Long documentId,
        VersionSummary from,
        VersionSummary to,
        boolean identical,
        boolean comparable,
        boolean completed,
        String note,
        int linesAdded,
        int linesRemoved,
        List<DiffLine> lines
) {

    public record VersionSummary(
            int versionNumber,
            String originalFilename,
            String contentType,
            long fileSize,
            String checksumSha256,
            LocalDateTime createdAt
    ) {
        public static VersionSummary from(DocumentVersion version) {
            return new VersionSummary(
                    version.getVersionNumber(),
                    version.getOriginalFilename(),
                    version.getContentType(),
                    version.getFileSize(),
                    version.getChecksumSha256(),
                    version.getCreatedAt());
        }
    }
}
