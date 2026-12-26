package com.proofly.service;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

/**
 * Stores uploaded files on local disk and reads them back.
 *
 * Security rules enforced here:
 *   - The uploaded filename is NEVER used as a path. Every file is written
 *     under a name this service generates (UUID + validated extension), so a
 *     name like "../../etc/passwd" or "..\\win.ini" cannot escape the root.
 *   - Only extensions on the allow-list are accepted.
 *   - The content type served on download is derived from the extension, not
 *     from what the client claimed, so a file cannot be re-served as
 *     something more dangerous than it is.
 *   - Reads re-verify that the resolved path is still inside the root.
 */
@Service
public class FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(FileStorageService.class);

    /**
     * Extension -> canonical content type. The extension is the real gate:
     * MultipartFile.getContentType() is supplied by the client and cannot be
     * trusted on its own.
     */
    private static final Map<String, String> ALLOWED_TYPES = Map.ofEntries(
            Map.entry("txt",  "text/plain"),
            Map.entry("md",   "text/markdown"),
            Map.entry("csv",  "text/csv"),
            Map.entry("json", "application/json"),
            Map.entry("xml",  "application/xml"),
            Map.entry("pdf",  "application/pdf"),
            Map.entry("doc",  "application/msword"),
            Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            Map.entry("xls",  "application/vnd.ms-excel"),
            Map.entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            Map.entry("ppt",  "application/vnd.ms-powerpoint"),
            Map.entry("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
            Map.entry("png",  "image/png"),
            Map.entry("jpg",  "image/jpeg"),
            Map.entry("jpeg", "image/jpeg")
    );

    private final Path root;
    private final long maxFileSizeBytes;

    public FileStorageService(
            @Value("${proofly.storage.root:../storage/documents}") String rootLocation,
            @Value("${proofly.storage.max-file-size-bytes:10485760}") long maxFileSizeBytes) {

        this.root = Paths.get(rootLocation).toAbsolutePath().normalize();
        this.maxFileSizeBytes = maxFileSizeBytes;
    }

    @PostConstruct
    void createRootIfMissing() {
        try {
            Files.createDirectories(root);
            log.info("Document storage root: {}", root);
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Cannot create storage root: " + root, exception);
        }
    }

    /** What a download should advertise, based on the stored extension. */
    public String canonicalContentType(String extension) {
        return ALLOWED_TYPES.getOrDefault(extension, "application/octet-stream");
    }

    public record StoredFile(
            String storedFilename,
            String originalFilename,
            String contentType,
            long size,
            String checksumSha256
    ) {}

    public StoredFile store(MultipartFile file) {

        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "File is required and must not be empty");
        }

        if (file.getSize() > maxFileSizeBytes) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
                    "File exceeds the maximum size of " + maxFileSizeBytes + " bytes");
        }

        // Strip any path component the client may have sent before looking at it.
        String originalFilename = StringUtils.cleanPath(
                StringUtils.hasText(file.getOriginalFilename())
                        ? Paths.get(file.getOriginalFilename()).getFileName().toString()
                        : "upload");

        String extension = extensionOf(originalFilename);

        if (!ALLOWED_TYPES.containsKey(extension)) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "File type '." + extension + "' is not allowed. Allowed: "
                            + ALLOWED_TYPES.keySet().stream().sorted().toList());
        }

        String contentType = canonicalContentType(extension);
        String storedFilename = UUID.randomUUID() + "." + extension;
        Path target = root.resolve(storedFilename).normalize();

        // Defence in depth: the name is ours, but never write outside the root.
        if (!target.startsWith(root)) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR, "Resolved path escapes storage root");
        }

        String checksum;
        try (InputStream in = file.getInputStream();
             DigestInputStream digestIn =
                     new DigestInputStream(in, MessageDigest.getInstance("SHA-256"))) {

            Files.copy(digestIn, target, StandardCopyOption.REPLACE_EXISTING);
            checksum = HexFormat.of().formatHex(digestIn.getMessageDigest().digest());
            deleteIfTransactionRollsBack(target);

        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Could not store the uploaded file", exception);
        }

        return new StoredFile(storedFilename, originalFilename, contentType,
                file.getSize(), checksum);
    }

    public Resource loadAsResource(String storedFilename) {
        Path target = root.resolve(storedFilename).normalize();

        if (!target.startsWith(root)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid file reference");
        }

        try {
            Resource resource = new UrlResource(target.toUri());
            if (!resource.exists() || !resource.isReadable()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Stored file is missing for this version");
            }
            return resource;
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Could not read the stored file", exception);
        }
    }

    /** Reads a stored file's bytes. Used for text comparison. */
    public byte[] readAllBytes(String storedFilename) {
        try (InputStream in = loadAsResource(storedFilename).getInputStream()) {
            return in.readAllBytes();
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Could not read the stored file", exception);
        }
    }

    /** Copies an existing stored file under a new name, for version restore. */
    public String copyStoredFile(String existingStoredFilename) {
        String extension = extensionOf(existingStoredFilename);
        String newName = UUID.randomUUID() + "." + extension;

        Path source = root.resolve(existingStoredFilename).normalize();
        Path target = root.resolve(newName).normalize();

        if (!source.startsWith(root) || !target.startsWith(root)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid file reference");
        }

        try {
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
            deleteIfTransactionRollsBack(target);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Could not copy the stored file", exception);
        }

        return newName;
    }

    /**
     * Deletes a just-written file if the surrounding transaction does not commit.
     *
     * The file has to exist before the version row that points at it can be
     * saved, so any later failure in the same transaction -- a constraint
     * violation, a validation error, a rejected status change -- would
     * otherwise leave a file on disk that nothing references and nothing ever
     * cleans up.
     *
     * Outside a transaction there is nothing to roll back and this does
     * nothing. Deletion runs in afterCompletion so it happens whether the
     * rollback was caused by an exception or by a marked-rollback-only
     * transaction.
     */
    private static void deleteIfTransactionRollsBack(Path target) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status == STATUS_COMMITTED) {
                            return;
                        }
                        try {
                            if (Files.deleteIfExists(target)) {
                                log.warn("Transaction did not commit; removed orphaned "
                                        + "file {}", target.getFileName());
                            }
                        } catch (IOException exception) {
                            log.error("Could not remove orphaned file {}",
                                    target.getFileName(), exception);
                        }
                    }
                });
    }

    private static String extensionOf(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        return filename.substring(dot + 1).toLowerCase();
    }
}
