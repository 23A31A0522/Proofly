package com.proofly.controller;

import com.proofly.dto.request.UpdateDocumentRequest;
import com.proofly.dto.response.DocumentComparisonResponse;
import com.proofly.dto.response.DocumentResponse;
import com.proofly.dto.response.DocumentVersionResponse;
import com.proofly.entity.DocumentStatus;
import com.proofly.entity.User;
import com.proofly.service.DocumentService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/documents")
@Validated
public class DocumentController {

    private final DocumentService documentService;

    public DocumentController(DocumentService documentService) {
        this.documentService = documentService;
    }

    /**
     * Upload is multipart: metadata as form fields, the file as a part.
     * Any authenticated role may upload; the uploader becomes the owner.
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentResponse> upload(
            @RequestParam @NotBlank @Size(max = 200) String title,
            @RequestParam(required = false) @Size(max = 1000) String description,
            @RequestParam(required = false) @Size(max = 1000) String changeNote,
            @RequestPart("file") MultipartFile file,
            @AuthenticationPrincipal User user) {

        DocumentResponse created =
                documentService.upload(user, title, description, changeNote, file);

        return ResponseEntity
                .created(java.net.URI.create("/api/documents/" + created.id()))
                .body(created);
    }

    @GetMapping
    public Page<DocumentResponse> list(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) DocumentStatus status,
            @PageableDefault(size = 20, sort = "updatedAt", direction = Sort.Direction.DESC)
            Pageable pageable,
            @AuthenticationPrincipal User user) {

        return documentService.list(user, search, status, pageable);
    }

    @GetMapping("/{id}")
    public DocumentResponse getById(@PathVariable Long id,
                                    @AuthenticationPrincipal User user) {
        return documentService.getById(id, user);
    }

    @GetMapping("/{id}/versions")
    public List<DocumentVersionResponse> listVersions(
            @PathVariable Long id,
            @AuthenticationPrincipal User user) {
        return documentService.listVersions(id, user);
    }

    /** Adds a new version to an existing document. Owner (or admin) only. */
    @PostMapping(value = "/{id}/versions",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public DocumentVersionResponse addVersion(
            @PathVariable Long id,
            @RequestParam(required = false) @Size(max = 1000) String changeNote,
            @RequestPart("file") MultipartFile file,
            @AuthenticationPrincipal User user) {

        return documentService.addVersion(id, user, changeNote, file);
    }

    /**
     * Restores an older version by appending it as a new one.
     * Nothing is deleted: the history keeps growing forwards.
     */
    @PostMapping("/{id}/versions/{versionNumber}/restore")
    @ResponseStatus(HttpStatus.CREATED)
    public DocumentVersionResponse restoreVersion(
            @PathVariable Long id,
            @PathVariable int versionNumber,
            @RequestParam(required = false) @Size(max = 1000) String changeNote,
            @AuthenticationPrincipal User user) {

        return documentService.restoreVersion(id, versionNumber, user, changeNote);
    }

    @PutMapping("/{id}")
    public DocumentResponse update(
            @PathVariable Long id,
            @Valid @RequestBody UpdateDocumentRequest request,
            @AuthenticationPrincipal User user) {

        return documentService.update(id, user, request.title(), request.description());
    }

    /** Archive rather than delete, so history and files survive. */
    @PatchMapping("/{id}/archive")
    public DocumentResponse archive(@PathVariable Long id,
                                    @AuthenticationPrincipal User user) {
        return documentService.archive(id, user);
    }

    /**
     * Downloads the current version, or a specific one via ?version=N.
     *
     * Always served as an attachment with the content type derived from the
     * stored extension — never inline, so an uploaded file cannot be rendered
     * in the browser's origin.
     */
    @GetMapping("/{id}/download")
    public ResponseEntity<org.springframework.core.io.Resource> download(
            @PathVariable Long id,
            @RequestParam(required = false) Integer version,
            @AuthenticationPrincipal User user) {

        DocumentService.DownloadPayload payload =
                documentService.download(id, version, user);

        String encodedName = UriUtils.encode(payload.filename(), StandardCharsets.UTF_8);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename*=UTF-8''" + encodedName)
                .header(HttpHeaders.CONTENT_TYPE, payload.contentType())
                .header(HttpHeaders.CONTENT_LENGTH, String.valueOf(payload.size()))
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("X-Content-Type-Options", "nosniff")
                .body(payload.resource());
    }

    /**
     * Compares two versions of a document.
     *
     * Example: /api/documents/7/compare?from=1&to=3
     */
    @GetMapping("/{id}/compare")
    public DocumentComparisonResponse compare(@PathVariable Long id,
                                              @RequestParam int from,
                                              @RequestParam int to,
                                              @AuthenticationPrincipal User user) {
        return documentService.compare(id, from, to, user);
    }
}

