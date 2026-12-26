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

    public DocumentService(DocumentRepository documentRepository,
                           DocumentVersionRepository versionRepository,
                           FileStorageService fileStorageService) {
        this.documentRepository = documentRepository;
        this.versionRepository = versionRepository;
        this.fileStorageService = fileStorageService;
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

        return new DownloadPayload(
                resource,
                version.getOriginalFilename(),
                version.getContentType(),
                version.getFileSize());
    }

    private Document findOrThrow(Long id) {
        return documentRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Document not found: " + id));
    }
}
