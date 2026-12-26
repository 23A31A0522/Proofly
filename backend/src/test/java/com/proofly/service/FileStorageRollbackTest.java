package com.proofly.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A stored file must not outlive a transaction that failed.
 *
 * The file is written before the version row that references it can be saved,
 * so without cleanup any later failure in the same transaction would leave an
 * unreferenced file on disk permanently.
 */
@SpringBootTest
class FileStorageRollbackTest {

    @Autowired private FileStorageService fileStorageService;
    @Autowired private PlatformTransactionManager transactionManager;

    @Value("${proofly.storage.root}")
    private String storageRoot;

    private MockMultipartFile file() {
        return new MockMultipartFile("file", "rollback.txt", "text/plain",
                "content".getBytes(StandardCharsets.UTF_8));
    }

    private Path storedPath(String storedFilename) {
        return Paths.get(storageRoot).resolve(storedFilename).normalize();
    }

    @Test
    @DisplayName("a committed transaction leaves the file in place")
    void fileSurvivesCommit() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);

        String storedFilename = template.execute(
                status -> fileStorageService.store(file()).storedFilename());

        assertThat(storedPath(storedFilename)).exists();
    }

    @Test
    @DisplayName("a rolled-back transaction removes the orphaned file")
    void fileIsRemovedOnRollback() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        String[] captured = new String[1];

        assertThatThrownBy(() -> template.execute(status -> {
            captured[0] = fileStorageService.store(file()).storedFilename();
            // Stand-in for any later failure in the same transaction: a
            // constraint violation, a validation error, a rejected status change.
            throw new IllegalStateException("something failed after the write");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(captured[0]).isNotNull();
        assertThat(storedPath(captured[0])).doesNotExist();
    }

    @Test
    @DisplayName("outside a transaction the file is kept, since nothing can roll back")
    void fileIsKeptWithoutATransaction() {
        String storedFilename = fileStorageService.store(file()).storedFilename();
        assertThat(storedPath(storedFilename)).exists();
    }
}
