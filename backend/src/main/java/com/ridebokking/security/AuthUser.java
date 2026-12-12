package com.ridebokking.security;

import com.ridebokking.user.Role;
import java.util.Set;
import java.util.UUID;

/** The logged-in user for the current request. */
public record AuthUser(Long id, Set<Role> roles, UUID sessionId) {
    public boolean has(Role r) { return roles.contains(r); }
    public boolean isSuperAdmin() { return roles.contains(Role.SUPER_ADMIN); }
}
