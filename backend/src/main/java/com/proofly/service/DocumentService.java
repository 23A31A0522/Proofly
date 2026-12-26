package com.proofly.service;

import com.proofly.dto.response.DocumentResponse;
import com.proofly.dto.response.DocumentVersionResponse;
import com.proofly.entity.*;
import com.proofly.repository.DocumentRepository;
import com.proofly.repository.DocumentVersionRepository;

import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class DocumentService {

    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository versionRepository;
    private final FileStorageService fileStorageService;
    private final AuditService auditService;

    public DocumentService(DocumentRepository documentRepository,
                           AuditService auditService,
                           DocumentVersionRepository versionRepository,
                           FileStorageService fileStorageService) {
        this.documentRepository = documentRepository;
        this.versionRepository = versionRepository;
        this.fileStorageService = fileStorageService;
        this.auditService = auditService;
    }

    /** Managers and admins oversee everything; employees see only their own. */
    private static boolean seesAllDocuments(User user) {
        return user.getRole() == Role.ADMIN || user.getRole() == Role.MANAGER;
    }

    private static void requireViewAccess(Document document, User user) {
        if (seesAllDocuments(user)) {
            return;
        }
        if (!document.getOwner().getId().equals(user.getId())) {
            // 404 rather than 403: a non-owner should not learn the id exists.
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Document not found: " + document.getId());
        }
    }

    /**
     * Creates a document and its first version in one step. Uploading is
     * always version 1 — there is no such thing as a document without content.
     */
    @Transactional
    public DocumentResponse upload(User uploader, String title, String description,
                                   String changeNote, MultipartFile file) {

        FileStorageService.StoredFile stored = fileStorageService.store(file);

        Document document = new Document();
        document.setTitle(title);
        document.setDescription(description);
        document.setOwner(uploader);
        document.setStatus(DocumentStatus.DRAFT);
        document.setCurrentVersionNo(1);
        documentRepository.save(document);

        DocumentVersion version = new DocumentVersion();
        version.setDocument(document);
        version.setVersionNumber(1);
        version.setStoredFilename(stored.storedFilename());
        version.setOriginalFilename(stored.originalFilename());
        version.setContentType(stored.contentType());
        version.setFileSize(stored.size());
        version.setChecksumSha256(stored.checksumSha256());
        version.setChangeNote(changeNote == null || changeNote.isBlank()
                ? "Initial upload" : changeNote);
        version.setCreatedBy(uploader);
        versionRepository.save(version);

        auditService.record(AuditAction.DOCUMENT_UPLOADED, "Document", document.getId(),
                "\"" + document.getTitle() + "\" as " + stored.originalFilename()
                        + " (" + stored.size() + " bytes)", uploader);

        return DocumentResponse.from(document);
    }

    @Transactional(readOnly = true)
    public Page<DocumentResponse> list(User user, String search,
                                       DocumentStatus status, Pageable pageable) {

        Long ownerFilter = seesAllDocuments(user) ? null : user.getId();
        String term = (search == null || search.isBlank()) ? null : search.trim();

        return documentRepository.search(ownerFilter, status, term, pageable)
                .map(DocumentResponse::from);
    }

    @Transactional(readOnly = true)
    public DocumentResponse getById(Long id, User user) {
        Document document = findOrThrow(id);
        requireViewAccess(document, user);
        return DocumentResponse.from(document);
    }

    @Transactional(readOnly = true)
    public List<DocumentVersionResponse> listVersions(Long documentId, User user) {
        Document document = findOrThrow(documentId);
        requireViewAccess(document, user);

        return versionRepository
                .findByDocumentIdOrderByVersionNumberDesc(documentId)
                .stream()
                .map(DocumentVersionResponse::from)
                .toList();
    }

    /** Everything a download response needs, resolved under one transaction. */
    public record DownloadPayload(
            Resource resource,
            String filename,
            String contentType,
            long size
    ) {}

    @Transactional(readOnly = true)
    public DownloadPayload download(Long documentId, Integer versionNumber, User user) {
        Document document = findOrThrow(documentId);
        requireViewAccess(document, user);

        int wanted = versionNumber != null ? versionNumber : document.getCurrentVersionNo();

        DocumentVersion version = versionRepository
                .findByDocumentIdAndVersionNumber(documentId, wanted)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Version " + wanted + " not found for document " + documentId));

        Resource resource = fileStorageService.loadAsResource(version.getStoredFilename());

        // This method runs read-only, so the record needs its own transaction.
        auditService.recordIndependently(AuditAction.DOCUMENT_DOWNLOADED,
                user.getId(), user.getEmail(), "Document", documentId,
                "Version " + wanted + " (" + version.getOriginalFilename() + ")");

        return new DownloadPayload(
                resource,
                version.getOriginalFilename(),
                version.getContentType(),
                version.getFileSize());
    }

    /**
     * Only the owner (or an admin) may change a document. Managers can read
     * everything for review purposes, but reviewing is not editing.
     */
    private static void requireEditAccess(Document document, User user) {
        if (user.getRole() == Role.ADMIN) {
            return;
        }
        if (!document.getOwner().getId().equals(user.getId())) {
            // Mirror the read rule: never confirm the id to a non-owner.
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Document not found: " + document.getId());
        }
    }

    /**
     * Content may only change while the document is editable. A version added
     * to something already submitted or approved would mean the approver
     * signed off on content that is no longer there.
     */
    private static void requireEditableStatus(Document document) {
        if (document.getStatus() != DocumentStatus.DRAFT
                && document.getStatus() != DocumentStatus.REJECTED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Document is " + document.getStatus()
                            + " and cannot be modified. Only DRAFT or REJECTED "
                            + "documents accept new versions.");
        }
    }

    /** Adds a new version. Earlier versions are never touched. */
    @Transactional
    public DocumentVersionResponse addVersion(Long documentId, User user,
                                              String changeNote, MultipartFile file) {

        Document document = findOrThrow(documentId);
        requireEditAccess(document, user);
        requireEditableStatus(document);

        FileStorageService.StoredFile stored = fileStorageService.store(file);

        int nextNumber = document.getCurrentVersionNo() + 1;

        DocumentVersion version = new DocumentVersion();
        version.setDocument(document);
        version.setVersionNumber(nextNumber);
        version.setStoredFilename(stored.storedFilename());
        version.setOriginalFilename(stored.originalFilename());
        version.setContentType(stored.contentType());
        version.setFileSize(stored.size());
        version.setChecksumSha256(stored.checksumSha256());
        version.setChangeNote(changeNote == null || changeNote.isBlank()
                ? "Version " + nextNumber : changeNote);
        version.setCreatedBy(user);
        versionRepository.save(version);

        document.setCurrentVersionNo(nextNumber);
        documentRepository.save(document);

        auditService.record(AuditAction.VERSION_ADDED, "Document", document.getId(),
                "Version " + nextNumber + " from " + stored.originalFilename(), user);

        return DocumentVersionResponse.from(version);
    }

    /**
     * Restores older content by creating a NEW version from it.
     *
     * History is append-only: restoring v2 when v5 is current produces v6 with
     * v2's bytes, and v1..v5 remain readable. Nothing is deleted or rewound.
     * The file is copied so each version owns its own file on disk.
     */
    @Transactional
    public DocumentVersionResponse restoreVersion(Long documentId, int versionNumber,
                                                  User user, String changeNote) {

        Document document = findOrThrow(documentId);
        requireEditAccess(document, user);
        requireEditableStatus(document);

        DocumentVersion source = versionRepository
                .findByDocumentIdAndVersionNumber(documentId, versionNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Version " + versionNumber + " not found for document " + documentId));

        if (source.getVersionNumber() == document.getCurrentVersionNo()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Version " + versionNumber + " is already the current version");
        }

        String copiedFilename =
                fileStorageService.copyStoredFile(source.getStoredFilename());

        int nextNumber = document.getCurrentVersionNo() + 1;

        DocumentVersion restored = new DocumentVersion();
        restored.setDocument(document);
        restored.setVersionNumber(nextNumber);
        restored.setStoredFilename(copiedFilename);
        restored.setOriginalFilename(source.getOriginalFilename());
        restored.setContentType(source.getContentType());
        restored.setFileSize(source.getFileSize());
        restored.setChecksumSha256(source.getChecksumSha256());
        restored.setChangeNote(changeNote == null || changeNote.isBlank()
                ? "Restored from version " + versionNumber : changeNote);
        restored.setCreatedBy(user);
        versionRepository.save(restored);

        document.setCurrentVersionNo(nextNumber);
        documentRepository.save(document);

        auditService.record(AuditAction.VERSION_RESTORED, "Document", document.getId(),
                "Version " + versionNumber + " restored as version " + nextNumber, user);

        return DocumentVersionResponse.from(restored);
    }

    @Transactional
    public DocumentResponse update(Long documentId, User user,
                                   String title, String description) {
        Document document = findOrThrow(documentId);
        requireEditAccess(document, user);
        requireEditableStatus(document);

        document.setTitle(title);
        document.setDescription(description);

        auditService.record(AuditAction.DOCUMENT_UPDATED, "Document", document.getId(),
                "Title now \"" + document.getTitle() + "\"", user);

        return DocumentResponse.from(documentRepository.save(document));
    }

    /**
     * Archiving replaces deletion: the row, its versions and its files all
     * stay, which is what makes the audit trail worth having.
     */
    @Transactional
    public DocumentResponse archive(Long documentId, User user) {
        Document document = findOrThrow(documentId);
        requireEditAccess(document, user);

        if (document.getStatus() == DocumentStatus.ARCHIVED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Document is already archived");
        }

        document.setStatus(DocumentStatus.ARCHIVED);

        auditService.record(AuditAction.DOCUMENT_ARCHIVED, "Document", document.getId(),
                "\"" + document.getTitle() + "\"", user);

        return DocumentResponse.from(documentRepository.save(document));
    }

    private Document findOrThrow(Long id) {
        return documentRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Document not found: " + id));
    }
}
