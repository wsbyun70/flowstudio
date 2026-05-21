package com.flowstudio.auth;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

public class FlowUser {

    private final String username;
    private final String passwordHash;
    private final boolean enabled;
    private final Set<String> roles;

    public FlowUser(String username, String passwordHash, boolean enabled, Set<String> roles) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.enabled = enabled;
        this.roles = roles == null
                ? Collections.<String>emptySet()
                : Collections.unmodifiableSet(new LinkedHashSet<>(roles));
    }

    public String getUsername() { return username; }
    public String getPasswordHash() { return passwordHash; }
    public boolean isEnabled() { return enabled; }
    public Set<String> getRoles() { return roles; }
}
