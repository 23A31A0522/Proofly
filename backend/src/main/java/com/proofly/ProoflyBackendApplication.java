package com.proofly;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/**
 * UserDetailsServiceAutoConfiguration is excluded deliberately.
 *
 * When no UserDetailsService bean exists, Boot helpfully creates an in-memory
 * user named "user" with a password printed to the log at every startup.
 * Proofly does not use it: authentication happens in JwtAuthenticationFilter,
 * and login verifies the hash directly in AuthService. Leaving the default in
 * place means a real, working account exists in the AuthenticationManager that
 * nobody intended — harmless only while formLogin and httpBasic stay disabled,
 * and a live credential the moment someone enables either.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class ProoflyBackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(ProoflyBackendApplication.class, args);
	}

}
