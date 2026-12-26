package com.proofly.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * One immutable file belonging to a document.
 *
 * Nothing here is ever updated after creation: a change produces a new row
 * with the next version number, which is what makes the history trustworthy.
 * storedFilename is a name this application generated — the uploaded filename
 * is kept only as display metadata and is never used as a path.
 */
@Entity
@Table(name = "document_versions")
public class DocumentVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "document_id", nullable = false, updatable = false)
    private Document document;

    @Column(name = "version_number", nullable = false, updatable = false)
    private int versionNumber;

    @Column(name = "stored_filename", nullable = false, updatable = false, length = 255)
    private String storedFilename;

    @Column(name = "original_filename", nullable = false, updatable = false, length = 255)
    private String originalFilename;

    @Column(name = "content_type", nullable = false, updatable = false, length = 120)
    private String contentType;

    @Column(name = "file_size", nullable = false, updatable = false)
    private long fileSize;

    @Column(name = "checksum_sha256", nullable = false, updatable = false, length = 64)
    private String checksumSha256;

    @Column(name = "change_note", length = 1000, updatable = false)
    private String changeNote;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false, updatable = false)
    private User createdBy;

    @Column(updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    public void onCreate() {
        createdAt = LocalDateTime.now();
    }

    public DocumentVersion() {}

    public Long getId() { return id; }
    public Document getDocument() { return document; }
    public int getVersionNumber() { return versionNumber; }
    public String getStoredFilename() { return storedFilename; }
    public String getOriginalFilename() { return originalFilename; }
    public String getContentType() { return contentType; }
    public long getFileSize() { return fileSize; }
    public String getChecksumSha256() { return checksumSha256; }
    public String getChangeNote() { return changeNote; }
    public User getCreatedBy() { return createdBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }

    public void setDocument(Document document) { this.document = document; }
    public void setVersionNumber(int versionNumber) { this.versionNumber = versionNumber; }
    public void setStoredFilename(String storedFilename) { this.storedFilename = storedFilename; }
    public void setOriginalFilename(String originalFilename) { this.originalFilename = originalFilename; }
    public void setContentType(String contentType) { this.contentType = contentType; }
    public void setFileSize(long fileSize) { this.fileSize = fileSize; }
    public void setChecksumSha256(String checksumSha256) { this.checksumSha256 = checksumSha256; }
    public void setChangeNote(String changeNote) { this.changeNote = changeNote; }
    public void setCreatedBy(User createdBy) { this.createdBy = createdBy; }
}
