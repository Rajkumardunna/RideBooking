package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.BusOperator;
import com.ridebokking.bus.domain.OperatorStaff;
import com.ridebokking.bus.repo.BusRepositories.OperatorRepository;
import com.ridebokking.bus.repo.BusRepositories.StaffRepository;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.geo.GeoRepositories.CityRepository;
import com.ridebokking.user.Role;
import com.ridebokking.user.User;
import com.ridebokking.user.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Operator registration, Admin verification and staff management. */
@Service
public class OperatorService {

    private static final Set<String> STAFF_ROLES = Set.of(OperatorStaff.OWNER, OperatorStaff.MANAGER, OperatorStaff.BOOKING_STAFF, OperatorStaff.BOARDING_STAFF);

    private final OperatorRepository operators;
    private final StaffRepository staff;
    private final UserRepository users;
    private final AuditService audit;
    private final CityRepository cities;
    @org.springframework.beans.factory.annotation.Autowired
    private com.ridebokking.launch.LaunchOffers launchOffers;

    public OperatorService(OperatorRepository operators, StaffRepository staff, UserRepository users, AuditService audit, CityRepository cities) {
        this.cities = cities;
        this.operators = operators;
        this.staff = staff;
        this.users = users;
        this.audit = audit;
    }

    public record RegisterRequest(String name, String legalName, String contactPhone, String email, String gstNumber, boolean supportsTransfer, Long baseCityId) {}

    @Transactional
    public BusOperator register(Long userId, RegisterRequest r) {
        if (r.name() == null || r.name().isBlank() || r.contactPhone() == null || r.contactPhone().isBlank()) {
            throw ApiException.badRequest("VALIDATION_FAILED", "Operator name and contact phone are required");
        }
        requireActiveCity(r.baseCityId());
        if (!staff.findByUserIdAndActiveTrue(userId).isEmpty()) {
            throw ApiException.conflict("ALREADY_OPERATOR_STAFF", "You are already staff of a bus operator");
        }
        BusOperator op = new BusOperator();
        op.setName(r.name().trim());
        op.setLegalName(r.legalName());
        op.setContactPhone(r.contactPhone().trim());
        op.setEmail(r.email());
        op.setGstNumber(r.gstNumber());
        op.setSupportsTransfer(r.supportsTransfer());
        op.setOwnerUserId(userId);
        op.setBaseCityId(r.baseCityId());
        operators.save(op);
        OperatorStaff s = new OperatorStaff();
        s.setOperatorId(op.getId());
        s.setUserId(userId);
        s.setStaffRole(OperatorStaff.OWNER);
        staff.save(s);
        audit.record(userId, "OPERATOR_REGISTERED", "BUS_OPERATOR", op.getId(), null, op.getName(), null);
        return op;
    }

    private static final Set<String> STATUSES = Set.of(BusOperator.PENDING, BusOperator.APPROVED, BusOperator.REJECTED, BusOperator.SUSPENDED);

    private void requireActiveCity(Long cityId) {
        if (cityId == null) throw ApiException.badRequest("CITY_REQUIRED", "Please choose the city your travels is based in");
        if (!cities.findById(cityId).map(c -> c.isActive()).orElse(false)) {
            throw ApiException.badRequest("CITY_NOT_AVAILABLE", "This city is not available. Please choose another city.");
        }
    }

    /**
     * Which status changes an admin may make. Super Admin: all. City Admin (operators of their cities only, checked
     * by the caller): approve or reject a new (PENDING) operator, and approve a rejected one again. Suspending and
     * reinstating a suspended operator stay with Super Admin.
     */
    public static boolean cityAdminMayChange(String oldStatus, String newStatus) {
        return (BusOperator.PENDING.equals(oldStatus) && (BusOperator.APPROVED.equals(newStatus) || BusOperator.REJECTED.equals(newStatus)))
                || (BusOperator.REJECTED.equals(oldStatus) && BusOperator.APPROVED.equals(newStatus));
    }

    /** Super Admin sets or corrects an operator's base city. Reason is required. */
    @Transactional
    public BusOperator setBaseCity(Long operatorId, Long cityId, String reason, Long actorId) {
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason");
        requireActiveCity(cityId);
        BusOperator op = operators.findById(operatorId).orElseThrow(() -> ApiException.notFound("Operator"));
        Long old = op.getBaseCityId();
        op.setBaseCityId(cityId);
        operators.save(op);
        audit.record(actorId, "OPERATOR_CITY_CHANGED", "BUS_OPERATOR", operatorId, old == null ? null : String.valueOf(old), String.valueOf(cityId), reason);
        return op;
    }

    /** Admin verification: APPROVED / REJECTED / SUSPENDED / back to APPROVED. Reason is required. */
    @Transactional
    public BusOperator setStatus(Long operatorId, String newStatus, String reason, Long actorId) {
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason");
        if (newStatus == null || !STATUSES.contains(newStatus)) throw ApiException.badRequest("INVALID_STATUS", "Unknown operator status");
        BusOperator op = operators.findById(operatorId).orElseThrow(() -> ApiException.notFound("Operator"));
        String old = op.getStatus();
        if (old.equals(newStatus)) return op;
        op.setStatus(newStatus);
        op.setStatusReason(reason);
        if (BusOperator.APPROVED.equals(newStatus) && op.getApprovedAt() == null) op.setApprovedAt(Instant.now());
        operators.save(op);
        // Staff of an approved operator get the OPERATOR role; it is removed when no approved operator is left.
        for (OperatorStaff s : staff.findByOperatorIdOrderByIdAsc(operatorId)) {
            if (s.isActive()) syncOperatorRole(s.getUserId());
        }
        if (BusOperator.APPROVED.equals(newStatus)) launchOffers.onOperatorApproved(op);
        audit.record(actorId, "OPERATOR_" + newStatus, "BUS_OPERATOR", operatorId, old, newStatus, reason);
        // Note: suspension stops NEW bookings (search hides the operator). Confirmed tickets stay valid.
        return op;
    }

    @Transactional
    public BusOperator updateProfile(OperatorAccess.Ctx ctx, String contactPhone, String email, Boolean supportsTransfer) {
        BusOperator op = operators.findById(ctx.operatorId()).orElseThrow();
        String old = "transfer=" + op.isSupportsTransfer();
        if (contactPhone != null && !contactPhone.isBlank()) op.setContactPhone(contactPhone.trim());
        if (email != null) op.setEmail(email.isBlank() ? null : email.trim());
        if (supportsTransfer != null) op.setSupportsTransfer(supportsTransfer);
        audit.record(ctx.userId(), "OPERATOR_PROFILE_UPDATED", "BUS_OPERATOR", op.getId(), old, "transfer=" + op.isSupportsTransfer(), null);
        return operators.save(op);
    }

    public record StaffView(Long id, Long userId, String name, String phone, String staffRole, boolean active) {}

    public List<StaffView> listStaff(Long operatorId) {
        return staff.findByOperatorIdOrderByIdAsc(operatorId).stream().map(s -> {
            User u = users.findById(s.getUserId()).orElse(null);
            return new StaffView(s.getId(), s.getUserId(), u == null ? "?" : u.getFullName(), u == null ? null : u.getPhone(), s.getStaffRole(), s.isActive());
        }).toList();
    }

    /** Owner adds an existing RideBooking user as staff. */
    @Transactional
    public StaffView addStaff(OperatorAccess.Ctx ctx, String phone, String staffRole) {
        if (!STAFF_ROLES.contains(staffRole) || OperatorStaff.OWNER.equals(staffRole)) {
            throw ApiException.badRequest("INVALID_STAFF_ROLE", "Staff role must be MANAGER, BOOKING_STAFF or BOARDING_STAFF");
        }
        User u = users.findByPhone(phone == null ? "" : phone.trim())
                .orElseThrow(() -> ApiException.badRequest("USER_NOT_FOUND", "No RideBooking account with this mobile number. Ask them to register first."));
        staff.findByUserIdAndActiveTrue(u.getId()).stream().filter(s -> !s.getOperatorId().equals(ctx.operatorId())).findAny()
                .ifPresent(s -> { throw ApiException.conflict("ALREADY_OPERATOR_STAFF", "This person is staff of another operator"); });
        OperatorStaff s = staff.findByOperatorIdAndUserId(ctx.operatorId(), u.getId()).orElseGet(OperatorStaff::new);
        s.setOperatorId(ctx.operatorId());
        s.setUserId(u.getId());
        s.setStaffRole(staffRole);
        s.setActive(true);
        staff.save(s);
        syncOperatorRole(u.getId());
        audit.record(ctx.userId(), "OPERATOR_STAFF_ADDED", "BUS_OPERATOR", ctx.operatorId(), null, u.getId() + ":" + staffRole, null);
        return new StaffView(s.getId(), u.getId(), u.getFullName(), u.getPhone(), staffRole, true);
    }

    @Transactional
    public void removeStaff(OperatorAccess.Ctx ctx, Long staffId) {
        OperatorStaff s = staff.findById(staffId).orElseThrow(() -> ApiException.notFound("Staff"));
        OperatorAccess.sameOperator(ctx, s.getOperatorId());
        if (OperatorStaff.OWNER.equals(s.getStaffRole())) throw ApiException.badRequest("CANNOT_REMOVE_OWNER", "The owner cannot be removed");
        s.setActive(false);
        staff.save(s);
        syncOperatorRole(s.getUserId());
        audit.record(ctx.userId(), "OPERATOR_STAFF_REMOVED", "BUS_OPERATOR", ctx.operatorId(), s.getUserId() + ":" + s.getStaffRole(), null, null);
    }

    private void syncOperatorRole(Long userId) {
        User u = users.findById(userId).orElse(null);
        if (u == null) return;
        boolean shouldHave = staff.findByUserIdAndActiveTrue(userId).stream()
                .anyMatch(s -> operators.findById(s.getOperatorId())
                        .map(o -> BusOperator.APPROVED.equals(o.getStatus()) || BusOperator.SUSPENDED.equals(o.getStatus())).orElse(false));
        if (shouldHave) u.getRoles().add(Role.OPERATOR);
        else u.getRoles().remove(Role.OPERATOR);
        users.save(u);
    }
}
