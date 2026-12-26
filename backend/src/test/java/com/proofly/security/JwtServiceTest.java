package com.proofly.security;

import com.proofly.entity.Role;
import com.proofly.entity.User;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.security.SignatureException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Plain unit tests — no Spring context, no database, no env vars.
 * Each JwtService is built with its own throwaway key.
 */
class JwtServiceTest {

    private static final long FIFTEEN_MINUTES = 15 * 60 * 1000L;

    private JwtService jwtService;
    private User user;

    /** A 64-byte key, Base64 encoded, as JwtService expects. */
    private static String randomSecret() {
        byte[] key = new byte[64];
        new java.security.SecureRandom().nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }

    @BeforeEach
    void setUp() {
        jwtService = new JwtService(randomSecret(), FIFTEEN_MINUTES);

        user = new User();
        user.setFullName("Test User");
        user.setEmail("test@proofly.test");
        user.setRole(Role.EMPLOYEE);
    }

    @Test
    @DisplayName("a freshly issued token carries the email and validates")
    void validTokenIsAccepted() {
        String token = jwtService.generateToken(user);

        assertThat(jwtService.extractUsername(token)).isEqualTo("test@proofly.test");
        assertThat(jwtService.isTokenValid(token, user)).isTrue();
    }

    @Test
    @DisplayName("an expired token is rejected with ExpiredJwtException")
    void expiredTokenIsRejected() {
        // Negative lifetime => the token is already past its expiry when issued.
        JwtService shortLived = new JwtService(randomSecret(), -1000L);
        String expired = shortLived.generateToken(user);

        assertThatThrownBy(() -> shortLived.isTokenValid(expired, user))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    @DisplayName("a token signed with a different key is rejected")
    void tokenFromAnotherKeyIsRejected() {
        String foreignToken = new JwtService(randomSecret(), FIFTEEN_MINUTES)
                .generateToken(user);

        assertThatThrownBy(() -> jwtService.extractUsername(foreignToken))
                .isInstanceOf(SignatureException.class);
    }

    @Test
    @DisplayName("a token for one user does not validate against another")
    void tokenDoesNotValidateForDifferentUser() {
        String token = jwtService.generateToken(user);

        User other = new User();
        other.setEmail("someone.else@proofly.test");
        other.setRole(Role.EMPLOYEE);

        assertThat(jwtService.isTokenValid(token, other)).isFalse();
    }

    @Test
    @DisplayName("expiresIn is reported in seconds, from configuration")
    void expiresInIsDerivedFromConfiguration() {
        assertThat(jwtService.getExpiresInSeconds()).isEqualTo(900);
        assertThat(new JwtService(randomSecret(), 60_000L).getExpiresInSeconds())
                .isEqualTo(60);
    }
}
