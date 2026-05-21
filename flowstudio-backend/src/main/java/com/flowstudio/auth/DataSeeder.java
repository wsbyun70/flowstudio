package com.flowstudio.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Seeds default accounts on every boot:
 *   admin / admin123  (roles: ADMIN, USER)
 *   user  / user123   (roles: USER)
 *
 * Existing accounts are left untouched — only inserted if missing.
 */
@Component
public class DataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final UserRepository repo;
    private final PasswordEncoder encoder;

    public DataSeeder(UserRepository repo, PasswordEncoder encoder) {
        this.repo = repo;
        this.encoder = encoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        seed("admin", "admin123", asSet("ADMIN", "USER"));
        seed("user", "user123", asSet("USER"));
    }

    private void seed(String username, String rawPassword, Set<String> roles) {
        if (repo.exists(username)) {
            log.debug("Seed skipped — user already exists: {}", username);
            return;
        }
        repo.save(username, encoder.encode(rawPassword), roles);
        log.info("Seeded user: {} with roles {}", username, roles);
    }

    private static Set<String> asSet(String... items) {
        Set<String> s = new LinkedHashSet<>();
        for (String i : items) s.add(i);
        return s;
    }
}
