package com.proofly.config;

import com.proofly.entity.Role;
import com.proofly.entity.User;
import com.proofly.repository.UserRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the first ADMIN account.
 *
 * Registration always produces an EMPLOYEE (so nobody can self-promote) and
 * only an ADMIN can create another ADMIN — which leaves a chicken-and-egg
 * problem on a fresh database. This resolves it, under strict conditions:
 *
 *   - it runs only when the database contains no ADMIN at all;
 *   - the email and password come from the environment, never from code;
 *   - if either is missing, it logs and does nothing.
 *
 * Deliberately no default password. A shipped default admin credential is one
 * of the most commonly exploited weaknesses in self-hosted applications.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final String adminEmail;
    private final String adminPassword;
    private final String adminName;

    public AdminBootstrap(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            @Value("${proofly.bootstrap.admin-email:}") String adminEmail,
            @Value("${proofly.bootstrap.admin-password:}") String adminPassword,
            @Value("${proofly.bootstrap.admin-name:Proofly Administrator}") String adminName) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.adminEmail = adminEmail;
        this.adminPassword = adminPassword;
        this.adminName = adminName;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {

        if (userRepository.existsByRole(Role.ADMIN)) {
            log.debug("Admin bootstrap skipped: an ADMIN already exists.");
            return;
        }

        if (adminEmail.isBlank() || adminPassword.isBlank()) {
            log.warn("""
                    No ADMIN account exists and no bootstrap credentials were supplied. \
                    Admin endpoints will be unusable. Set PROOFLY_ADMIN_EMAIL and \
                    PROOFLY_ADMIN_PASSWORD and restart to create the first administrator.""");
            return;
        }

        if (userRepository.existsByEmail(adminEmail)) {
            log.warn("Admin bootstrap skipped: {} already exists with a non-ADMIN role. "
                    + "Promote it with PATCH /api/users/{id}/role, or choose another email.",
                    adminEmail);
            return;
        }

        User admin = new User();
        admin.setFullName(adminName);
        admin.setEmail(adminEmail);
        admin.setPassword(passwordEncoder.encode(adminPassword));
        admin.setRole(Role.ADMIN);
        admin.setActive(true);

        userRepository.save(admin);

        // The password is never logged.
        log.info("Bootstrap ADMIN created for {}. Change this password after first login.",
                adminEmail);
    }
}
