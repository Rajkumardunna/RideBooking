package com.ridebokking.admin;

import com.ridebokking.auth.AuthDtos;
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
    private final AuthService auth;

    public AdminUserController(UserRepository users, UserSessionRepository sessions, AdminCityScopeRepository scopes, AuditService audit,
                               PasswordEncoder encoder, NotificationService notifications, AdminScope adminScope, AuthService auth) {
        this.auth = auth;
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
    /**
     * Edit an admin account. {@code staffRoles} and {@code cityIds} are optional: when staffRoles is given, the admin roles
     * (Super Admin, City Admin, Support Admin) and the City Admin cities are changed in the same save. Other roles stay.
     */
    public record StaffDetailsRequest(
            @NotBlank @Size(min = 2, max = 120) String fullName,
            @Pattern(regexp = "^$|^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$", message = "Enter a valid email") String email,
            @NotBlank String reason, Set<Role> staffRoles, List<Long> cityIds) {}

    public record PhoneChangeOtpRequest(
            @NotBlank @Pattern(regexp = "^[6-9][0-9]{9}$", message = "Enter a valid 10-digit mobile number") String newPhone) {}
    /** currentPassword: only when a Super Admin changes their own number. */
    public record PhoneChangeRequest(
            @NotBlank @Pattern(regexp = "^[6-9][0-9]{9}$", message = "Enter a valid 10-digit mobile number") String newPhone,
            @NotBlank String otp, @NotBlank String reason, String currentPassword) {}

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN','CITY_ADMIN')")
    public Page<AdminUserView> search(@RequestParam(required = false) String q, @RequestParam(required = false) String status,
                                      @RequestParam(required = false) Role role, @RequestParam(defaultValue = "0") int page) {
        String query = q == null || q.isBlank() ? null : q.trim();
        String st = status == null || status.isBlank() ? null : status;
        List<Long> cities = adminScope.cityFilter();
        if (cities != null) {
            // City Admin or city-limited Support Admin: only drivers and riders of their own cities.
            return users.searchInCities(cities, query, st, role == null ? null : role.name(), PageRequest.of(page, 50)).map(this::view);
        }
        // Only a Super Admin sees Super Admin accounts. City Admin and Support Admin never see them.
        boolean hideSuperAdmins = !CurrentUser.require().isSuperAdmin();
        if (hideSuperAdmins && role == Role.SUPER_ADMIN) return Page.empty(PageRequest.of(page, 50));
        return users.search(query, st, role, hideSuperAdmins, PageRequest.of(page, 50)).map(this::view);
    }

    /** Admin User Management: Super Admin, City Admin and Support Admin accounts. Only Super Admin. */
    @GetMapping("/admins")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Page<AdminUserView> admins(@RequestParam(required = false) String q, @RequestParam(required = false) String status,
                                      @RequestParam(required = false) Role role, @RequestParam(defaultValue = "0") int page) {
        if (role != null && !STAFF_ROLES.contains(role)) throw ApiException.badRequest("STAFF_ROLE_REQUIRED", "Choose Super Admin, City Admin or Support Admin");
        String query = q == null || q.isBlank() ? null : q.trim();
        String st = status == null || status.isBlank() ? null : status;
        return users.searchStaff(query, st, role, PageRequest.of(page, 50)).map(this::view);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN','CITY_ADMIN')")
    public AdminUserView get(@PathVariable Long id) {
        checkInMyCities(id);
        return view(visibleUser(id));
    }

    /** City Admin and a Support Admin with assigned cities only reach people of their own cities. */
    private void checkInMyCities(Long id) {
        List<Long> cities = adminScope.cityFilter();
        if (cities != null && !users.isInCities(id, cities)) throw ApiException.forbidden("This person is not in your cities");
    }

    /**
     * Loads an account for the current admin. A Super Admin account is hidden from City Admin and Support Admin:
     * for them it does not exist (404), so they can neither see nor act on it.
     */
    private User visibleUser(Long id) {
        User u = users.findById(id).orElseThrow(() -> ApiException.notFound("User"));
        if (u.hasRole(Role.SUPER_ADMIN) && !CurrentUser.require().isSuperAdmin()) throw ApiException.notFound("User");
        return u;
    }

    @PostMapping("/{id}/suspend")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    @Transactional
    public AdminUserView suspend(@PathVariable Long id, @Valid @RequestBody ReasonRequest r) {
        User u = visibleUser(id);
        checkInMyCities(id);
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
        User u = visibleUser(id);
        checkInMyCities(id);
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

    /** dateOfBirth null = clear it, so the person can enter it again. */
    public record DateOfBirthRequest(java.time.LocalDate dateOfBirth, @NotBlank String reason) {}

    /** Corrects a date of birth the person can no longer change (account.dob.locked). Birthday offers already used stay used. */
    @PutMapping("/{id}/date-of-birth")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    @Transactional
    public AdminUserView correctDateOfBirth(@PathVariable Long id, @Valid @RequestBody DateOfBirthRequest r) {
        User u = visibleUser(id);
        checkInMyCities(id);
        if (User.DELETED.equals(u.getStatus())) throw ApiException.badRequest("USER_DELETED", "A deleted account cannot be changed");
        if (!CurrentUser.require().isSuperAdmin()) {
            if (u.getId().equals(CurrentUser.id())) throw ApiException.badRequest("SELF_ACTION", "You cannot change your own date of birth here");
            if (isStaff(u)) throw ApiException.forbidden("Only Super Admin can change an admin account");
        }
        AuthService.checkDateOfBirth(r.dateOfBirth());
        String old = u.getDateOfBirth() == null ? "-" : u.getDateOfBirth().toString();
        u.setDateOfBirth(r.dateOfBirth());
        u.setDateOfBirthSetAt(r.dateOfBirth() == null ? null : Instant.now());
        u.setUpdatedAt(Instant.now());
        audit.record(CurrentUser.id(), "DATE_OF_BIRTH_CHANGED", "USER", id, old, r.dateOfBirth() == null ? "-" : r.dateOfBirth().toString(), r.reason());
        return view(users.save(u));
    }

    /** Switches an admin account off (for example, the person left). Signs it out everywhere. Only Super Admin. */
    @PostMapping("/{id}/deactivate")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Transactional
    public AdminUserView deactivate(@PathVariable Long id, @Valid @RequestBody ReasonRequest r) {
        User u = staffAccount(id);
        if (u.getId().equals(CurrentUser.id())) throw ApiException.badRequest("SELF_ACTION", "You cannot deactivate your own account");
        if (User.DELETED.equals(u.getStatus())) throw ApiException.badRequest("USER_DELETED", "A deleted account cannot be changed");
        String old = u.getStatus();
        u.setStatus(User.DEACTIVATED);
        u.setSuspensionReason(r.reason());
        u.setUpdatedAt(Instant.now());
        sessions.revokeAll(u.getId(), Instant.now());
        audit.record(CurrentUser.id(), "STAFF_DEACTIVATED", "USER", id, old, User.DEACTIVATED, r.reason());
        return view(users.save(u));
    }

    /** Name and email of an admin account (the sign-in mobile number has its own OTP-checked change, see changePhone). */
    @PutMapping("/{id}/details")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Transactional
    public AdminUserView updateStaffDetails(@PathVariable Long id, @Valid @RequestBody StaffDetailsRequest r) {
        User u = staffAccount(id);
        String email = r.email() == null || r.email().isBlank() ? null : r.email().trim().toLowerCase();
        if (email != null) {
            users.findByEmailIgnoreCase(email).filter(o -> !o.getId().equals(u.getId())).ifPresent(o -> {
                throw ApiException.conflict("EMAIL_ALREADY_USED", "This email is already used by another account");
            });
        }
        String old = "name=" + u.getFullName() + " email=" + (u.getEmail() == null ? "-" : u.getEmail());
        u.setFullName(r.fullName().trim());
        if (!java.util.Objects.equals(email, u.getEmail())) {
            u.setEmail(email);
            u.setEmailVerified(false);
        }
        u.setUpdatedAt(Instant.now());
        audit.record(CurrentUser.id(), "STAFF_DETAILS_CHANGED", "USER", id, old,
                "name=" + u.getFullName() + " email=" + (u.getEmail() == null ? "-" : u.getEmail()), r.reason());
        users.save(u);
        if (r.staffRoles() != null) changeStaffRoles(u, r.staffRoles(), r.cityIds(), r.reason());
        return view(u);
    }

    /**
     * Step 1 of changing an account's sign-in mobile number: a code goes to the NEW number (TEST mode on DEV shows it
     * on screen). Only Super Admin, for any account: admins, customers, drivers and operators.
     */
    @PostMapping("/{id}/phone/send-otp")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public AuthDtos.SendOtpResponse sendPhoneChangeOtp(@PathVariable Long id, @Valid @RequestBody PhoneChangeOtpRequest r) {
        phoneChangeTarget(id, r.newPhone());
        return auth.sendPhoneChangeOtp(r.newPhone());
    }

    /**
     * Step 2: moves the account to the new number once the code from the new number is entered. The old number stops
     * working for sign-in at once, every session of the account is signed out, the old number gets an SMS notice and
     * the change is audited. A Super Admin changing their own number also confirms with their current password.
     */
    @PutMapping("/{id}/phone")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Transactional(noRollbackFor = ApiException.class)
    public AdminUserView changePhone(@PathVariable Long id, @Valid @RequestBody PhoneChangeRequest r) {
        User u = phoneChangeTarget(id, r.newPhone());
        boolean self = u.getId().equals(CurrentUser.id());
        if (self && (r.currentPassword() == null || !encoder.matches(r.currentPassword(), u.getPasswordHash()))) {
            throw ApiException.badRequest("PASSWORD_WRONG", "Enter your current password to change your own mobile number");
        }
        auth.verifyPhoneChangeOtp(r.newPhone(), r.otp().trim());
        String oldPhone = u.getPhone();
        User notice = new User();
        notice.setId(u.getId());
        notice.setPhone(oldPhone);
        notice.setFullName(u.getFullName());
        u.setPhone(r.newPhone());
        u.setPhoneVerified(true);
        u.setUpdatedAt(Instant.now());
        users.saveAndFlush(u);
        sessions.revokeAll(u.getId(), Instant.now());
        audit.record(CurrentUser.id(), "USER_PHONE_CHANGED", "USER", id, oldPhone, r.newPhone(), r.reason());
        trySms(notice, "Your RideBooking sign-in mobile number was changed to one ending " + tail(r.newPhone())
                + ". If you did not ask for this, contact RideBooking support.");
        trySms(u, "This number is now the sign-in mobile number of your RideBooking account. Please sign in again.");
        return view(u);
    }

    /** The account whose number may move to {@code newPhone}. Deleted accounts and numbers already in use are refused. */
    private User phoneChangeTarget(Long id, String newPhone) {
        User u = visibleUser(id);
        if (User.DELETED.equals(u.getStatus())) throw ApiException.badRequest("USER_DELETED", "A deleted account cannot be changed");
        if (newPhone.equals(u.getPhone())) throw ApiException.badRequest("SAME_PHONE", "This is already the account's mobile number");
        if (users.existsByPhone(newPhone)) {
            throw ApiException.conflict("PHONE_ALREADY_REGISTERED", "This mobile number already belongs to another account");
        }
        return u;
    }

    private void trySms(User to, String text) {
        try {
            notifications.sendSms(to, text);
        } catch (RuntimeException ignored) {
            // A notice that cannot be delivered must not undo the change; the audit log keeps the record.
        }
    }

    private static String tail(String phone) {
        return phone == null || phone.length() < 4 ? "****" : phone.substring(phone.length() - 4);
    }

    /**
     * Admin roles and cities of an admin account, from the Edit dialog. Customer, Driver and Operator roles stay.
     * City Admin needs at least one city. Support Admin cities are optional: none means all cities.
     */
    private void changeStaffRoles(User u, Set<Role> staffRoles, List<Long> cityIds, String reason) {
        Set<Role> staff = EnumSet.noneOf(Role.class);
        staff.addAll(staffRoles);
        if (staff.isEmpty() || !STAFF_ROLES.containsAll(staff)) {
            throw ApiException.badRequest("STAFF_ROLE_REQUIRED", "Choose Super Admin, City Admin or Support Admin. To stop someone's admin access, use Deactivate.");
        }
        if (u.getId().equals(CurrentUser.id()) && u.hasRole(Role.SUPER_ADMIN) && !staff.contains(Role.SUPER_ADMIN)) {
            throw ApiException.badRequest("SELF_ACTION", "You cannot remove your own Super Admin role");
        }
        List<Long> cities = cityIds == null ? List.of() : cityIds.stream().distinct().toList();
        if (staff.contains(Role.CITY_ADMIN) && cities.isEmpty()) throw ApiException.badRequest("CITY_REQUIRED", "City Admin needs at least one city");
        Set<Role> wanted = EnumSet.noneOf(Role.class);
        wanted.addAll(u.getRoles());
        wanted.removeAll(STAFF_ROLES);
        wanted.add(Role.CUSTOMER);
        wanted.addAll(staff);
        List<Long> newCities = citiesFor(staff, cities);
        List<Long> oldCities = scopes.cityIdsFor(u.getId());
        boolean citiesChanged = !new TreeSet<>(oldCities).equals(new TreeSet<>(newCities));
        if (wanted.equals(u.getRoles()) && !citiesChanged) return;
        String old = new TreeSet<>(u.getRoles()) + " cities=" + oldCities;
        u.getRoles().clear();
        u.getRoles().addAll(wanted);
        users.save(u);
        scopes.clear(u.getId());
        newCities.forEach(c -> scopes.add(u.getId(), c));
        audit.record(CurrentUser.id(), "USER_ROLES_CHANGED", "USER", u.getId(), old,
                new TreeSet<>(wanted) + " cities=" + newCities, reason);
    }

    /** Admin roles that keep a city list: City Admin (required) and Support Admin (optional, none = all cities). */
    private static boolean hasCityScope(Set<Role> roles) {
        return roles.contains(Role.CITY_ADMIN) || roles.contains(Role.SUPPORT_ADMIN);
    }

    /** The cities to store for these roles. A Super Admin always works on all cities, so no list is kept. */
    private static List<Long> citiesFor(Set<Role> roles, List<Long> cityIds) {
        if (roles.contains(Role.SUPER_ADMIN) || !hasCityScope(roles) || cityIds == null) return List.of();
        return cityIds.stream().distinct().toList();
    }

    /**
     * Reset access for an admin account: the current password stops working at once, every session is signed out,
     * and the person sets a new password with Forgot password (OTP to their own mobile). No password is set or shown.
     */
    @PostMapping("/{id}/reset-access")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Transactional
    public AdminUserView resetAccess(@PathVariable Long id, @Valid @RequestBody ReasonRequest r) {
        User u = staffAccount(id);
        if (u.getId().equals(CurrentUser.id())) throw ApiException.badRequest("SELF_ACTION", "Use Forgot password to change your own password");
        u.setPasswordHash(encoder.encode(Refs.token(32)));
        u.setUpdatedAt(Instant.now());
        sessions.revokeAll(u.getId(), Instant.now());
        audit.record(CurrentUser.id(), "STAFF_ACCESS_RESET", "USER", id, null, null, r.reason());
        notifications.sendSms(u, "Your RideBooking admin access was reset. Set a new password with Forgot password on the admin portal, using this mobile number.");
        return view(users.save(u));
    }

    private User staffAccount(Long id) {
        User u = users.findById(id).orElseThrow(() -> ApiException.notFound("User"));
        if (!isStaff(u)) throw ApiException.badRequest("NOT_STAFF_ACCOUNT", "This is not an admin account");
        return u;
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
        if (wanted.contains(Role.CITY_ADMIN) && (r.cityIds() == null || r.cityIds().isEmpty())) {
            throw ApiException.badRequest("CITY_REQUIRED", "City Admin needs at least one city");
        }
        List<Long> newCities = citiesFor(wanted, r.cityIds());
        scopes.clear(u.getId());
        newCities.forEach(c -> scopes.add(u.getId(), c));
        audit.record(CurrentUser.id(), "USER_ROLES_CHANGED", "USER", id, old, new TreeSet<>(wanted) + " cities=" + newCities, r.reason());
        return view(u);
    }

    /**
     * Super Admin creates an account for a new City Admin, Support Admin or Super Admin. No password is set or shown:
     * the new staff member sets their own with "Forgot password" (OTP to their mobile), then signs in on the admin portal.
     * Someone who already has a RideBooking account gets the role through Edit roles instead.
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
        List<Long> newCities = citiesFor(wanted, r.cityIds());
        newCities.forEach(c -> scopes.add(u.getId(), c));
        audit.record(CurrentUser.id(), "STAFF_ACCOUNT_CREATED", "USER", u.getId(), null,
                new TreeSet<>(u.getRoles()) + (newCities.isEmpty() ? "" : " cities=" + newCities), r.reason());
        notifications.sendSms(u, "You have been added to RideBooking as staff. Set your password with Forgot password on the admin portal, using this mobile number.");
        return view(u);
    }

    @GetMapping("/stats")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    public Map<String, Long> stats() {
        adminScope.requireAllCities(); // platform totals: not for a city-limited Support Admin
        return Map.of("total", users.count(), "active", users.countByStatus(User.ACTIVE),
                "suspended", users.countByStatus(User.SUSPENDED), "deleted", users.countByStatus(User.DELETED));
    }

    private AdminUserView view(User u) {
        return new AdminUserView(AuthService.view(u), u.getStatus(), u.getSuspensionReason(), u.getCreatedAt(),
                hasCityScope(u.getRoles()) && !u.hasRole(Role.SUPER_ADMIN) ? scopes.cityIdsFor(u.getId()) : List.of());
    }
}
