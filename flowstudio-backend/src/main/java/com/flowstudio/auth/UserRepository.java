package com.flowstudio.auth;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Component
public class UserRepository {

    private final JdbcTemplate jdbc;

    public UserRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public FlowUser findByUsername(String username) {
        if (username == null) return null;
        List<FlowUser> rows = jdbc.query(
                "SELECT username, password_hash, enabled FROM users WHERE username = ?",
                (rs, i) -> new FlowUser(
                        rs.getString("username"),
                        rs.getString("password_hash"),
                        rs.getBoolean("enabled"),
                        loadRoles(rs.getString("username"))),
                username);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private Set<String> loadRoles(String username) {
        List<String> roles = jdbc.queryForList(
                "SELECT role FROM user_roles WHERE username = ?", String.class, username);
        return new LinkedHashSet<>(roles);
    }

    public boolean exists(String username) {
        Integer cnt = jdbc.queryForObject(
                "SELECT COUNT(*) FROM users WHERE username = ?", Integer.class, username);
        return cnt != null && cnt > 0;
    }

    public void save(String username, String passwordHash, Set<String> roles) {
        if (exists(username)) {
            jdbc.update("UPDATE users SET password_hash = ?, enabled = TRUE WHERE username = ?",
                    passwordHash, username);
            jdbc.update("DELETE FROM user_roles WHERE username = ?", username);
        } else {
            jdbc.update("INSERT INTO users (username, password_hash, enabled) VALUES (?, ?, TRUE)",
                    username, passwordHash);
        }
        for (String role : roles) {
            jdbc.update("INSERT INTO user_roles (username, role) VALUES (?, ?)", username, role);
        }
    }
}
