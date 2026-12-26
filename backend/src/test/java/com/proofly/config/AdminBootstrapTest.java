package com.proofly.config;

import com.proofly.entity.Role;
import com.proofly.entity.User;
import com.proofly.repository.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The runner is driven directly rather than through context startup: it fires
 * before any test could seed the rows it is meant to act on.
 */
@SpringBootTest
class AdminBootstrapTest {

    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @BeforeEach
    void clean() {
        userRepository.deleteAll();
    }

    private AdminBootstrap bootstrap(String email, String password, boolean reset) {
        return new AdminBootstrap(userRepository, passwordEncoder, email, password,
                "Proofly Administrator", reset);
    }

    @Test
    @DisplayName("creates the first admin when none exists")
    void createsFirstAdmin() {
        bootstrap("boot@proofly.test", "FirstPass123", false).run(null);

        User admin = userRepository.findByEmail("boot@proofly.test").orElseThrow();
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(admin.isActive()).isTrue();
        // Stored hashed, never in the clear.
        assertThat(admin.getPassword()).isNotEqualTo("FirstPass123");
        assertThat(passwordEncoder.matches("FirstPass123", admin.getPassword())).isTrue();
    }

    @Test
    @DisplayName("does nothing without credentials")
    void doesNothingWithoutCredentials() {
        bootstrap("", "", false).run(null);
        assertThat(userRepository.count()).isZero();
    }

    @Test
    @DisplayName("does not touch an existing admin on a normal start")
    void leavesExistingAdminAlone() {
        bootstrap("boot@proofly.test", "FirstPass123", false).run(null);
        String before = userRepository.findByEmail("boot@proofly.test")
                .orElseThrow().getPassword();

        bootstrap("boot@proofly.test", "DifferentPass456", false).run(null);

        String after = userRepository.findByEmail("boot@proofly.test")
                .orElseThrow().getPassword();
        assertThat(after).isEqualTo(before);
    }

    // ---------------- break-glass ----------------

    @Test
    @DisplayName("the reset flag restores a locked-out admin's password")
    void resetRecoversLockedOutAdmin() {
        bootstrap("boot@proofly.test", "FirstPass123", false).run(null);

        bootstrap("boot@proofly.test", "RecoveredPass789", true).run(null);

        User admin = userRepository.findByEmail("boot@proofly.test").orElseThrow();
        assertThat(passwordEncoder.matches("RecoveredPass789", admin.getPassword())).isTrue();
        assertThat(passwordEncoder.matches("FirstPass123", admin.getPassword())).isFalse();
    }

    @Test
    @DisplayName("the reset flag also restores role and active state")
    void resetRestoresRoleAndActive() {
        User demoted = new User();
        demoted.setFullName("Locked Out");
        demoted.setEmail("boot@proofly.test");
        demoted.setPassword(passwordEncoder.encode("OldPass123"));
        demoted.setRole(Role.EMPLOYEE);
        demoted.setActive(false);
        userRepository.save(demoted);

        bootstrap("boot@proofly.test", "RecoveredPass789", true).run(null);

        User recovered = userRepository.findByEmail("boot@proofly.test").orElseThrow();
        assertThat(recovered.getRole()).isEqualTo(Role.ADMIN);
        assertThat(recovered.isActive()).isTrue();
    }

    @Test
    @DisplayName("the reset flag alone creates nothing")
    void resetDoesNotCreateAccounts() {
        bootstrap("ghost@proofly.test", "RecoveredPass789", true).run(null);
        assertThat(userRepository.count()).isZero();
    }

    @Test
    @DisplayName("the reset flag without a password changes nothing")
    void resetWithoutPasswordChangesNothing() {
        bootstrap("boot@proofly.test", "FirstPass123", false).run(null);
        String before = userRepository.findByEmail("boot@proofly.test")
                .orElseThrow().getPassword();

        bootstrap("boot@proofly.test", "", true).run(null);

        assertThat(userRepository.findByEmail("boot@proofly.test")
                .orElseThrow().getPassword()).isEqualTo(before);
    }
}
