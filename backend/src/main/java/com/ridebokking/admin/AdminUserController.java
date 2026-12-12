package com.ridebokking.admin;

import com.ridebokking.auth.AuthDtos.UserView;
import com.ridebokking.auth.AuthService;
import com.ridebokking.auth.UserSessionRepository;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.geo.GeoRepositories.AdminCityScopeRepository;
import com.ridebokking.security.CurrentUser;
import com.ridebokking.user.Role;
import com.ridebokking.user.User;
import com.ridebokking.user.UserRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** Admin: customer and staff accounts, suspension and roles. */
@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {

    /** Roles that are given through their own approval flows, not by editing roles directly. */
    private static final Set<Role> FLOW_ROLES = EnumSet.of(Role.DRIVER, Role.OPERATOR);

    private final UserRepository users;
    private final UserSessionRepository sessions;
    private final AdminCityScopeRepository scopes;
    private final AuditService audit;

    public AdminUserController(UserRepository users, UserSessionRepository sessions, AdminCityScopeRepository scopes, AuditService audit) {
        this.users = users;
        this.sessions = sessions;
        this.scopes = scopes;
        this.audit = audit;
    }

    public record AdminUserView(UserView user, String status, String suspensionReason, Instant createdAt, List<Long> adminCityIds) {}
    public record ReasonRequest(@NotBlank String reason) {}
    public record RolesRequest(@NotNull Set<Role> roles, List<Long> cityIds, @NotBlank String reason) {}

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN','CITY_ADMIN')")
    public Page<AdminUserView> search(@RequestParam(required = false) String q, @RequestParam(required = false) String status,
                                      @RequestParam(required = false) Role role, @RequestParam(defaultValue = "0") int page) {
        return users.search(q == null || q.isBlank() ? null : q.trim(), status == null || status.isBlank() ? null : status, role,
                PageRequest.of(page, 50)).map(this::view);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN','CITY_ADMIN')")
    public AdminUserView get(@PathVariable Long id) {
        return view(users.findById(id).orElseThrow(() -> ApiException.notFound("User")));
    }

    @PostMapping("/{id}/suspend")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    @Transactional
    public AdminUserView suspend(@PathVariable Long id, @Valid @RequestBody ReasonRequest r) {
        User u = users.findById(id).orElseThrow(() -> ApiException.notFound("User"));
        if (u.getId().equals(CurrentUser.id())) throw ApiException.badRequest("SELF_ACTION", "You cannot suspend your own account");
        if (u.hasRole(Role.SUPER_ADMIN) && !CurrentUser.require().isSuperAdmin()) throw ApiException.forbidden("Only Super Admin can suspend a Super Admin");
        String old = u.getStatus();
        u.setStatus(User.SUSPENDED);
        u.setSuspensionReason(r.reason());
        u.setUpdatedAt(Instant.now());
        sessions.revokeAll(u.getId(), Instant.now());
        audit.record(CurrentUser.id(), "USER_SUSPENDED", "USER", id, old, User.SUSPENDED, r.reason());
        return view(users.save(u));
    }

    @PostMapping("/{id}/reactivate")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    @Transactional
    public AdminUserView reactivate(@PathVariable Long id, @Valid @RequestBody ReasonRequest r) {
        User u = users.findById(id).orElseThrow(() -> ApiException.notFound("User"));
        if (User.DELETED.equals(u.getStatus())) throw ApiException.badRequest("USER_DELETED", "A deleted account cannot be reactivated");
        String old = u.getStatus();
        u.setStatus(User.ACTIVE);
        u.setSuspensionReason(null);
        u.setUpdatedAt(Instant.now());
        audit.record(CurrentUser.id(), "USER_REACTIVATED", "USER", id, old, User.ACTIVE, r.reason());
        return view(users.save(u));
    }

    /** Role and permission management. Only Super Admin. DRIVER/OPERATOR come from their approval flows. */
    @PutMapping("/{id}/roles")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Transactional
    public AdminUserView setRoles(@PathVariable Long id, @Valid @RequestBody RolesRequest r) {
        User u = users.findById(id).orElseThrow(() -> ApiException.notFound("User"));
        Set<Role> wanted = EnumSet.noneOf(Role.class);
        wanted.addAll(r.roles());
        for (Role fr : FLOW_ROLES) {
            if (wanted.contains(fr) != u.hasRole(fr)) {
                throw ApiException.badRequest("ROLE_NEEDS_APPROVAL_FLOW", fr + " role is given or removed through its approval screen");
            }
        }
        wanted.add(Role.CUSTOMER);
        if (u.getId().equals(CurrentUser.id()) && !wanted.contains(Role.SUPER_ADMIN)) {
            throw ApiException.badRequest("SELF_ACTION", "You cannot remove your own Super Admin role");
        }
        String old = new TreeSet<>(u.getRoles()).toString();
        u.getRoles().clear();
        u.getRoles().addAll(wanted);
        users.save(u);
        scopes.clear(u.getId());
        if (wanted.contains(Role.CITY_ADMIN)) {
            if (r.cityIds() == null || r.cityIds().isEmpty()) throw ApiException.badRequest("CITY_REQUIRED", "City Admin needs at least one city");
            r.cityIds().forEach(c -> scopes.add(u.getId(), c));
        }
        audit.record(CurrentUser.id(), "USER_ROLES_CHANGED", "USER", id, old, new TreeSet<>(wanted) + " cities=" + r.cityIds(), r.reason());
        return view(u);
    }

    @GetMapping("/stats")
    public Map<String, Long> stats() {
        return Map.of("total", users.count(), "active", users.countByStatus(User.ACTIVE),
                "suspended", users.countByStatus(User.SUSPENDED), "deleted", users.countByStatus(User.DELETED));
    }

    private AdminUserView view(User u) {
        return new AdminUserView(AuthService.view(u), u.getStatus(), u.getSuspensionReason(), u.getCreatedAt(),
                u.hasRole(Role.CITY_ADMIN) ? scopes.cityIdsFor(u.getId()) : List.of());
    }
}
