package com.ridebokking.admin;

import com.ridebokking.auth.AuthDtos.UserView;
import com.ridebokking.auth.AuthService;
import com.ridebokking.auth.UserSessionRepository;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.Refs;
import com.ridebokking.notification.NotificationService;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.geo.AdminScope;
import com.ridebokking.geo.GeoRepositories.AdminCityScopeRepository;
import com.ridebokking.security.CurrentUser;
import com.ridebokking.user.Role;
import com.ridebokking.user.User;
import com.ridebokking.user.UserRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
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
    private final PasswordEncoder encoder;
    private final AdminScope adminScope;
    private final NotificationService notifications;

    public AdminUserController(UserRepository users, UserSessionRepository sessions, AdminCityScopeRepository scopes, AuditService audit,
                               PasswordEncoder encoder, NotificationService notifications, AdminScope adminScope) {
        this.users = users;
        this.sessions = sessions;
        this.scopes = scopes;
        this.audit = audit;
        this.encoder = encoder;
        this.notifications = notifications;
        this.adminScope = adminScope;
    }

    /** Admin roles that only a Super Admin can give, through this screen. Never through public registration. */
    private static final Set<Role> STAFF_ROLES = EnumSet.of(Role.SUPER_ADMIN, Role.CITY_ADMIN, Role.SUPPORT_ADMIN);

    public record AdminUserView(UserView user, String status, String suspensionReason, Instant createdAt, List<Long> adminCityIds) {}
    public record ReasonRequest(@NotBlank String reason) {}
    public record CreateStaffRequest(
            @NotBlank @Pattern(regexp = "^[6-9][0-9]{9}$", message = "Enter a valid 10-digit mobile number") String phone,
            @NotBlank @Size(min = 2, max = 120) String fullName,
            @Pattern(regexp = "^$|^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$", message = "Enter a valid email") String email,
            @NotNull Set<Role> roles, List<Long> cityIds, @NotBlank String reason) {}
    public record RolesRequest(@NotNull Set<Role> roles, List<Long> cityIds, @NotBlank String reason) {}

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN','CITY_ADMIN')")
    public Page<AdminUserView> search(@RequestParam(required = false) String q, @RequestParam(required = false) String status,
                                      @RequestParam(required = false) Role role, @RequestParam(defaultValue = "0") int page) {
        String query = q == null || q.isBlank() ? null : q.trim();
        String st = status == null || status.isBlank() ? null : status;
        List<Long> cities = adminScope.cityFilter();
        if (cities != null) {
            // City Admin: only drivers and riders of their own cities.
            return users.searchInCities(cities, query, st, role == null ? null : role.name(), PageRequest.of(page, 50)).map(this::view);
        }
        return users.search(query, st, role, PageRequest.of(page, 50)).map(this::view);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN','CITY_ADMIN')")
    public AdminUserView get(@PathVariable Long id) {
        List<Long> cities = adminScope.cityFilter();
        if (cities != null && !users.isInCities(id, cities)) throw ApiException.forbidden("This person is not in your cities");
        return view(users.findById(id).orElseThrow(() -> ApiException.notFound("User")));
    }

    @PostMapping("/{id}/suspend")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    @Transactional
    public AdminUserView suspend(@PathVariable Long id, @Valid @RequestBody ReasonRequest r) {
        User u = users.findById(id).orElseThrow(() -> ApiException.notFound("User"));
        if (u.getId().equals(CurrentUser.id())) throw ApiException.badRequest("SELF_ACTION", "You cannot suspend your own account");
        if (isStaff(u) && !CurrentUser.require().isSuperAdmin()) throw ApiException.forbidden("Only Super Admin can suspend an admin account");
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
        if (u.getId().equals(CurrentUser.id())) throw ApiException.badRequest("SELF_ACTION", "You cannot reactivate your own account");
        if (isStaff(u) && !CurrentUser.require().isSuperAdmin()) {
            throw ApiException.forbidden("Only Super Admin can reactivate an admin account");
        }
        String old = u.getStatus();
        u.setStatus(User.ACTIVE);
        u.setSuspensionReason(null);
        u.setUpdatedAt(Instant.now());
        audit.record(CurrentUser.id(), "USER_REACTIVATED", "USER", id, old, User.ACTIVE, r.reason());
        return view(users.save(u));
    }

    /** Super Admin, City Admin and Support Admin accounts: only Super Admin may suspend or reactivate them. */
    private static boolean isStaff(User u) {
        return u.hasRole(Role.SUPER_ADMIN) || u.hasRole(Role.CITY_ADMIN) || u.hasRole(Role.SUPPORT_ADMIN);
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

    /**
     * Super Admin creates an account for a new City Admin, Support Admin or Super Admin. No password is set or shown:
     * the new staff member sets their own with "Forgot password" (OTP to their mobile), then signs in on their portal.
     * Someone who already has a RideBokking account gets the role through Edit roles instead.
     */
    @PostMapping("/staff")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Transactional
    public AdminUserView createStaff(@Valid @RequestBody CreateStaffRequest r) {
        Set<Role> wanted = EnumSet.noneOf(Role.class);
        wanted.addAll(r.roles());
        wanted.remove(Role.CUSTOMER);
        if (wanted.isEmpty() || !STAFF_ROLES.containsAll(wanted)) {
            throw ApiException.badRequest("STAFF_ROLE_REQUIRED", "Choose Super Admin, City Admin or Support Admin");
        }
        if (users.existsByPhone(r.phone())) {
            throw ApiException.conflict("PHONE_ALREADY_REGISTERED", "This mobile number already has an account. Use Edit roles on that account instead.");
        }
        String email = r.email() == null || r.email().isBlank() ? null : r.email().trim().toLowerCase();
        if (email != null && users.findByEmailIgnoreCase(email).isPresent()) {
            throw ApiException.conflict("EMAIL_ALREADY_USED", "This email is already used by another account");
        }
        if (wanted.contains(Role.CITY_ADMIN) && (r.cityIds() == null || r.cityIds().isEmpty())) {
            throw ApiException.badRequest("CITY_REQUIRED", "City Admin needs at least one city");
        }
        User u = new User();
        u.setPhone(r.phone());
        u.setFullName(r.fullName().trim());
        u.setEmail(email);
        // Random secret nobody knows: the account can only be used after its owner sets a password through OTP.
        u.setPasswordHash(encoder.encode(Refs.token(32)));
        u.setPhoneVerified(false);
        u.getRoles().add(Role.CUSTOMER);
        u.getRoles().addAll(wanted);
        users.save(u);
        if (wanted.contains(Role.CITY_ADMIN)) r.cityIds().forEach(c -> scopes.add(u.getId(), c));
        audit.record(CurrentUser.id(), "STAFF_ACCOUNT_CREATED", "USER", u.getId(), null,
                new TreeSet<>(u.getRoles()) + (wanted.contains(Role.CITY_ADMIN) ? " cities=" + r.cityIds() : ""), r.reason());
        notifications.sendSms(u, "You have been added to RideBokking as staff. Set your password with Forgot password on your portal, using this mobile number.");
        return view(u);
    }

    @GetMapping("/stats")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    public Map<String, Long> stats() {
        return Map.of("total", users.count(), "active", users.countByStatus(User.ACTIVE),
                "suspended", users.countByStatus(User.SUSPENDED), "deleted", users.countByStatus(User.DELETED));
    }

    private AdminUserView view(User u) {
        return new AdminUserView(AuthService.view(u), u.getStatus(), u.getSuspensionReason(), u.getCreatedAt(),
                u.hasRole(Role.CITY_ADMIN) ? scopes.cityIdsFor(u.getId()) : List.of());
    }
}
