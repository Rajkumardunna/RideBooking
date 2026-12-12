package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.BusOperator;
import com.ridebokking.bus.domain.OperatorStaff;
import com.ridebokking.bus.repo.BusRepositories.OperatorRepository;
import com.ridebokking.bus.repo.BusRepositories.StaffRepository;
import com.ridebokking.common.ApiException;
import java.util.Arrays;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Operator staff rules. Every /api/operator call works only on the caller's own operator
 * (operator isolation), and each action needs one of the allowed staff roles.
 *  OWNER: everything. MANAGER: buses, routes, trips, pricing, reports.
 *  BOOKING_STAFF: bookings and passenger lists. BOARDING_STAFF: boarding, trip status, location.
 */
@Component
public class OperatorAccess {

    public static final String[] ANY = {OperatorStaff.OWNER, OperatorStaff.MANAGER, OperatorStaff.BOOKING_STAFF, OperatorStaff.BOARDING_STAFF};
    public static final String[] MANAGE = {OperatorStaff.OWNER, OperatorStaff.MANAGER};
    public static final String[] BOOKINGS = {OperatorStaff.OWNER, OperatorStaff.MANAGER, OperatorStaff.BOOKING_STAFF};
    public static final String[] BOARDING = {OperatorStaff.OWNER, OperatorStaff.MANAGER, OperatorStaff.BOARDING_STAFF};
    public static final String[] OWNER = {OperatorStaff.OWNER};

    private final StaffRepository staff;
    private final OperatorRepository operators;

    public OperatorAccess(StaffRepository staff, OperatorRepository operators) {
        this.staff = staff;
        this.operators = operators;
    }

    public record Ctx(Long userId, Long operatorId, String staffRole, BusOperator operator) {}

    /** Finds the caller's approved operator and checks the staff role. */
    public Ctx require(Long userId, String... roles) {
        OperatorStaff s = staff.findByUserIdAndActiveTrue(userId).stream().findFirst()
                .orElseThrow(() -> ApiException.forbidden("You are not staff of any bus operator"));
        BusOperator op = operators.findById(s.getOperatorId()).orElseThrow(() -> ApiException.notFound("Operator"));
        // A SUSPENDED operator can still serve already confirmed trips (boarding, status, lists),
        // but cannot create new trips (checked in InventoryService). Confirmed tickets are never dropped silently.
        if (!BusOperator.APPROVED.equals(op.getStatus()) && !BusOperator.SUSPENDED.equals(op.getStatus())) {
            throw ApiException.forbidden("Your operator account is " + op.getStatus().toLowerCase());
        }
        Set<String> allowed = Set.copyOf(Arrays.asList(roles));
        if (!allowed.contains(s.getStaffRole())) {
            throw ApiException.forbidden("Your staff role (" + s.getStaffRole() + ") cannot do this");
        }
        return new Ctx(userId, op.getId(), s.getStaffRole(), op);
    }

    public static void sameOperator(Ctx ctx, Long operatorId) {
        if (!ctx.operatorId().equals(operatorId)) throw ApiException.notFound("Record"); // never reveal other operators' data
    }
}
