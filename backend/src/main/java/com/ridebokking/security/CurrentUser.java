package com.ridebokking.security;

import com.ridebokking.common.ApiException;
import com.ridebokking.user.Role;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Easy access to the logged-in user inside services and controllers. */
public final class CurrentUser {
    private CurrentUser() {}

    public static Optional<AuthUser> get() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a != null && a.getPrincipal() instanceof AuthUser u) return Optional.of(u);
        return Optional.empty();
    }

    public static AuthUser require() {
        return get().orElseThrow(() -> ApiException.unauthorized("Please log in"));
    }

    public static Long id() { return require().id(); }

    public static Long idOrNull() { return get().map(AuthUser::id).orElse(null); }

    public static void requireRole(Role role) {
        if (!require().has(role)) throw ApiException.forbidden("This action needs the " + role + " role");
    }
}
