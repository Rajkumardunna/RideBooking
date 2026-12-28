package com.ridebokking.driver;

import com.ridebokking.auth.AuthService;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.driver.DriverRepositories.*;
import com.ridebokking.geo.AdminScope;
import com.ridebokking.notification.NotificationService;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Driver money: ledger (earnings), monthly bonuses and settlements (payouts).
 * Ledger rule: + means the platform owes the driver, - means the driver owes the platform
 * (for example cash already collected from the customer).
 */
@Service
public class EarningsService {

    private static final Logger log = LoggerFactory.getLogger(EarningsService.class);
    private static final ZoneId IST = DriverService.IST;

    private final LedgerRepository ledger;
    private final BonusPlanRepository bonusPlans;
    private final DriverBonusRepository bonuses;
    private final SettlementRepository settlements;
    private final DriverProfileRepository profiles;
    private final JdbcTemplate jdbc;
    private final SettingsService settings;
    private final AuditService audit;
    private final NotificationService notifications;
    private final AdminScope scope;

    public EarningsService(LedgerRepository ledger, BonusPlanRepository bonusPlans, DriverBonusRepository bonuses,
                           SettlementRepository settlements, DriverProfileRepository profiles, JdbcTemplate jdbc,
                           SettingsService settings, AuditService audit, NotificationService notifications, AdminScope scope) {
        this.ledger = ledger;
        this.bonusPlans = bonusPlans;
        this.bonuses = bonuses;
        this.settlements = settlements;
        this.profiles = profiles;
        this.jdbc = jdbc;
        this.settings = settings;
        this.audit = audit;
        this.notifications = notifications;
        this.scope = scope;
    }

    // ------------------------------------------------------------------ ledger

    @Transactional
    public LedgerEntry add(Long driverId, String type, BigDecimal amount, String mode, String rideType, Long rideId,
                           String reference, String note, boolean settleable, Long createdBy) {
        LedgerEntry e = new LedgerEntry();
        e.setDriverUserId(driverId);
        e.setEntryType(type);
        e.setAmount(amount.setScale(2, java.math.RoundingMode.HALF_UP));
        e.setPaymentMode(mode);
        e.setRideType(rideType);
        e.setRideId(rideId);
        e.setReference(reference);
        e.setNote(note);
        e.setSettleable(settleable);
        e.setCreatedBy(createdBy);
        return ledger.save(e);
    }

    /** Admin adjustment (plus or minus) with reason and audit. */
    @Transactional
    public LedgerEntry adjust(Long driverId, BigDecimal amount, String reason, Long adminId) {
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason");
        if (amount == null || amount.signum() == 0) throw ApiException.badRequest("INVALID_AMOUNT", "Amount cannot be zero");
        DriverProfile p = profiles.findById(driverId).orElseThrow(() -> ApiException.notFound("Driver"));
        scope.checkCity(p.getCityId());
        LedgerEntry e = add(driverId, "ADJUSTMENT", amount, "NA", null, null, null, reason, true, adminId);
        audit.record(adminId, "LEDGER_ADJUSTMENT", "DRIVER", driverId, null, amount, reason);
        return e;
    }

    /** completedRides: rides that are paid (they are the money below). unpaidRides: finished, but no payment recorded yet. */
    public record Earnings(String period, Instant from, int completedRides, int unpaidRides, BigDecimal rideEarnings, BigDecimal cashCollected,
                           BigDecimal onlineEarnings, BigDecimal bonuses, BigDecimal subscriptionPaid, BigDecimal refundsAndPenalties,
                           BigDecimal adjustments, BigDecimal unsettledBalance, List<LedgerEntry> entries, List<Settlement> settlements) {}

    public Earnings earnings(Long driverId, String period) {
        LocalDate today = LocalDate.now(IST);
        LocalDate fromDay = switch (period == null ? "DAILY" : period) {
            case "WEEKLY" -> today.minusDays(today.getDayOfWeek().getValue() - 1L);
            case "MONTHLY" -> today.withDayOfMonth(1);
            default -> today;
        };
        Instant from = fromDay.atStartOfDay(IST).toInstant();
        List<LedgerEntry> list = ledger.findByDriverUserIdAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(driverId, from);
        BigDecimal ride = BigDecimal.ZERO, cash = BigDecimal.ZERO, online = BigDecimal.ZERO, bonus = BigDecimal.ZERO,
                sub = BigDecimal.ZERO, refunds = BigDecimal.ZERO, adj = BigDecimal.ZERO;
        Set<Long> rides = new HashSet<>();
        for (LedgerEntry e : list) {
            switch (e.getEntryType()) {
                case "RIDE_EARNING" -> {
                    ride = ride.add(e.getAmount());
                    if ("ONLINE".equals(e.getPaymentMode())) online = online.add(e.getAmount());
                    if (e.getRideId() != null) rides.add(e.getRideId());
                }
                case "CASH_COLLECTED" -> cash = cash.add(e.getAmount().negate());
                case "BONUS" -> bonus = bonus.add(e.getAmount());
                case "SUBSCRIPTION" -> sub = sub.add(e.getAmount().negate());
                case "REFUND", "DRIVER_CANCEL_PENALTY", "COMMISSION" -> refunds = refunds.add(e.getAmount());
                default -> adj = adj.add(e.getAmount());
            }
        }
        return new Earnings(period == null ? "DAILY" : period, from, rides.size(), unpaidRides(driverId, from), ride, cash, online, bonus, sub, refunds, adj,
                ledger.unsettledBalance(driverId), list, settlements.findByDriverUserIdOrderByCreatedAtDesc(driverId));
    }

    private int unpaidRides(Long driverId, Instant from) {
        Integer n = jdbc.queryForObject("select count(*) from local_rides where driver_user_id = ? and status = 'COMPLETED' and payment_status <> 'PAID' and completed_at >= ?",
                Integer.class, driverId, java.sql.Timestamp.from(from));
        return n == null ? 0 : n;
    }

    // ------------------------------------------------------------------ bonuses

    @Transactional
    public BonusPlan saveBonusPlan(Long id, String vehicleType, Long cityId, String name, int target, BigDecimal amount,
                                   BigDecimal minRating, LocalDate from, LocalDate to, boolean active, String reason, Long adminId) {
        if (!Vehicle.LOCAL_TYPES.contains(vehicleType)) throw ApiException.badRequest("INVALID_VEHICLE_TYPE", "Bonus plans are for BIKE, AUTO or CAB");
        if (target < 1 || amount == null || amount.signum() <= 0) throw ApiException.badRequest("INVALID_PLAN", "Target and amount must be more than zero");
        if (from == null || to == null || to.isBefore(from)) throw ApiException.badRequest("INVALID_DATES", "Check the validity dates");
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason");
        if (cityId != null) scope.checkCity(cityId);
        else if (scope.allowedCityIds() != null) throw ApiException.forbidden("City Admin must choose one of their cities");
        BonusPlan p = id == null ? new BonusPlan() : bonusPlans.findById(id).orElseThrow(() -> ApiException.notFound("Bonus plan"));
        String old = id == null ? null : p.getName() + " target=" + p.getRideTarget() + " amount=" + p.getBonusAmount() + " active=" + p.isActive();
        p.setVehicleType(vehicleType);
        p.setCityId(cityId);
        p.setName(name);
        p.setRideTarget(target);
        p.setBonusAmount(amount);
        p.setMinRating(minRating);
        p.setValidFrom(from);
        p.setValidTo(to);
        p.setActive(active);
        bonusPlans.save(p);
        audit.record(adminId, id == null ? "BONUS_PLAN_CREATED" : "BONUS_PLAN_UPDATED", "BONUS_PLAN", p.getId(), old,
                p.getName() + " target=" + target + " amount=" + amount + " active=" + active, reason);
        return p;
    }

    /** Only COMPLETED and PAID LocalRide rides with a vehicle of the plan type, inside the validity dates, count. */
    public int eligibleRides(Long driverId, BonusPlan plan) {
        Instant from = plan.getValidFrom().atStartOfDay(IST).toInstant();
        Instant to = plan.getValidTo().plusDays(1).atStartOfDay(IST).toInstant();
        Integer n = jdbc.queryForObject("""
                select count(*) from local_rides r join vehicles v on v.id = r.vehicle_id
                where r.driver_user_id = ? and r.status = 'COMPLETED' and r.payment_status = 'PAID'
                  and v.vehicle_type = ? and r.completed_at >= ? and r.completed_at < ?
                  and (cast(? as bigint) is null or r.city_id = ?)
                """, Integer.class, driverId, plan.getVehicleType(), java.sql.Timestamp.from(from), java.sql.Timestamp.from(to),
                plan.getCityId(), plan.getCityId());
        return n == null ? 0 : n;
    }

    /** Recalculates progress for every driver with a vehicle of the plan type. */
    @Transactional
    public List<DriverBonus> evaluate(Long planId) {
        BonusPlan plan = bonusPlans.findById(planId).orElseThrow(() -> ApiException.notFound("Bonus plan"));
        List<Long> drivers = jdbc.queryForList("""
                select distinct p.user_id from driver_profiles p join vehicles v on v.owner_user_id = p.user_id
                where p.status in ('APPROVED','SUSPENDED') and v.vehicle_type = ?
                """, Long.class, plan.getVehicleType());
        List<DriverBonus> out = new ArrayList<>();
        for (Long d : drivers) {
            DriverProfile prof = profiles.findById(d).orElse(null);
            if (prof == null) continue;
            if (plan.getCityId() != null && !plan.getCityId().equals(prof.getCityId())) continue;
            DriverBonus b = bonuses.findByPlanIdAndDriverUserId(planId, d).orElseGet(() -> {
                DriverBonus n = new DriverBonus();
                n.setPlanId(planId);
                n.setDriverUserId(d);
                n.setStatus("IN_PROGRESS");
                n.setAmount(plan.getBonusAmount());
                return n;
            });
            if (List.of("APPROVED", "PAID", "REJECTED").contains(b.getStatus())) { out.add(b); continue; }
            int count = eligibleRides(d, plan);
            boolean ratingOk = plan.getMinRating() == null || prof.getRatingCount() == 0 || prof.getRatingAvg().compareTo(plan.getMinRating()) >= 0;
            b.setRidesCounted(count);
            b.setStatus(count >= plan.getRideTarget() && ratingOk ? "ELIGIBLE" : "IN_PROGRESS");
            b.setUpdatedAt(Instant.now());
            if (count > 0 || b.getId() != null) out.add(bonuses.save(b));
        }
        return out;
    }

    /** Admin approves an ELIGIBLE bonus: a BONUS line is added and paid in the next settlement. */
    @Transactional
    public DriverBonus decideBonus(Long bonusId, boolean approve, String note, Long adminId) {
        DriverBonus b = bonuses.findById(bonusId).orElseThrow(() -> ApiException.notFound("Bonus"));
        profiles.findById(b.getDriverUserId()).ifPresent(p -> scope.checkCity(p.getCityId()));
        if (!"ELIGIBLE".equals(b.getStatus())) throw ApiException.conflict("BONUS_NOT_ELIGIBLE", "Only ELIGIBLE bonuses can be decided (now " + b.getStatus() + ")");
        if (!approve && (note == null || note.isBlank())) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason");
        b.setStatus(approve ? "APPROVED" : "REJECTED");
        b.setApprovedBy(adminId);
        b.setApprovedAt(Instant.now());
        b.setNote(note);
        b.setUpdatedAt(Instant.now());
        if (approve) {
            add(b.getDriverUserId(), "BONUS", b.getAmount(), "NA", null, null, "BONUS:" + b.getId(), "Monthly bonus", true, adminId);
        }
        audit.record(adminId, "BONUS_" + b.getStatus(), "BONUS", bonusId, "ELIGIBLE", b.getStatus(), note);
        notifications.notify(b.getDriverUserId(), "BONUS_UPDATE", AuthService.params("message", approve
                ? "Bonus of Rs " + b.getAmount() + " approved. It will be paid in your next settlement."
                : "Bonus was not approved: " + note), "Bonus", "{message}");
        return bonuses.save(b);
    }

    public record BonusProgress(BonusPlan plan, int ridesCounted, String status) {}

    public List<BonusProgress> driverBonuses(Long driverId) {
        DriverProfile p = profiles.findById(driverId).orElse(null);
        if (p == null) return List.of();
        LocalDate today = LocalDate.now(IST);
        Set<String> types = new HashSet<>(jdbc.queryForList("select vehicle_type from vehicles where owner_user_id = ? and status = 'APPROVED'", String.class, driverId));
        List<BonusProgress> out = new ArrayList<>();
        for (BonusPlan plan : bonusPlans.findByActiveTrueAndValidFromLessThanEqualAndValidToGreaterThanEqual(today, today)) {
            if (!types.contains(plan.getVehicleType())) continue;
            if (plan.getCityId() != null && !plan.getCityId().equals(p.getCityId())) continue;
            String status = bonuses.findByPlanIdAndDriverUserId(plan.getId(), driverId).map(DriverBonus::getStatus).orElse("IN_PROGRESS");
            out.add(new BonusProgress(plan, eligibleRides(driverId, plan), status));
        }
        return out;
    }

    // ------------------------------------------------------------------ settlements

    /**
     * Creates one settlement per driver of this cycle from all unsettled ledger lines before 'now'.
     * Only positive totals are paid; a zero or negative total stays open and is carried forward.
     */
    @Transactional
    public List<Settlement> generate(String cycle, Instant now) {
        List<Settlement> created = new ArrayList<>();
        for (DriverProfile p : profiles.findBySettlementCycleAndStatusIn(cycle, List.of(DriverProfile.APPROVED, DriverProfile.SUSPENDED))) {
            List<LedgerEntry> open = ledger.findByDriverUserIdAndSettleableTrueAndSettlementIdIsNullAndCreatedAtBefore(p.getUserId(), now);
            if (open.isEmpty()) continue;
            BigDecimal total = open.stream().map(LedgerEntry::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (total.signum() <= 0) continue;
            Settlement s = new Settlement();
            s.setDriverUserId(p.getUserId());
            s.setCycle(cycle);
            s.setPeriodEnd(now);
            s.setAmount(total);
            s.setEntryCount(open.size());
            s.setStatus("PENDING");
            settlements.save(s);
            for (LedgerEntry e : open) e.setSettlementId(s.getId());
            ledger.saveAll(open);
            created.add(s);
            notifications.notify(p.getUserId(), "SETTLEMENT_UPDATE", AuthService.params("message",
                    "Settlement of Rs " + total + " created. Status: PENDING."), "Settlement", "{message}");
        }
        return created;
    }

    /** Hourly check: at the Admin-set hour, run DAILY; on the set weekday WEEKLY; on the set day MONTHLY. */
    @Scheduled(cron = "0 5 * * * *", zone = "Asia/Kolkata")
    @Transactional
    public void scheduledSettlements() {
        ZonedDateTime now = ZonedDateTime.now(IST);
        if (now.getHour() != settings.getInt("settlement.process_hour", 10)) return;
        generate("DAILY", now.toInstant());
        String weekday = settings.getString("settlement.weekly_day", "MONDAY");
        if (now.getDayOfWeek().name().equalsIgnoreCase(weekday)) generate("WEEKLY", now.toInstant());
        if (now.getDayOfMonth() == Math.min(28, Math.max(1, settings.getInt("settlement.monthly_day", 1)))) generate("MONTHLY", now.toInstant());
        log.info("Scheduled settlements done for {}", now.toLocalDate());
    }

    /** Admin moves a settlement: PENDING → PROCESSING → COMPLETED or FAILED. Failed lines are released for the next run. */
    @Transactional
    public Settlement updateSettlement(Long id, String newStatus, String referenceOrReason, Long adminId) {
        Settlement s = settlements.findById(id).orElseThrow(() -> ApiException.notFound("Settlement"));
        profiles.findById(s.getDriverUserId()).ifPresent(p -> scope.checkCity(p.getCityId()));
        String old = s.getStatus();
        boolean ok = switch (newStatus) {
            case "PROCESSING" -> "PENDING".equals(old);
            case "COMPLETED", "FAILED" -> "PENDING".equals(old) || "PROCESSING".equals(old);
            default -> false;
        };
        if (!ok) throw ApiException.conflict("INVALID_SETTLEMENT_STATUS", "Cannot move settlement from " + old + " to " + newStatus);
        if (("COMPLETED".equals(newStatus) || "FAILED".equals(newStatus)) && (referenceOrReason == null || referenceOrReason.isBlank())) {
            throw ApiException.badRequest("REASON_REQUIRED", "Please give the bank reference or the failure reason");
        }
        s.setStatus(newStatus);
        s.setUpdatedBy(adminId);
        if ("COMPLETED".equals(newStatus)) {
            s.setReference(referenceOrReason);
            s.setProcessedAt(Instant.now());
            for (LedgerEntry e : ledger.findBySettlementId(s.getId())) {
                if (e.getReference() != null && e.getReference().startsWith("BONUS:")) {
                    bonuses.findById(Long.valueOf(e.getReference().substring(6))).ifPresent(b -> {
                        b.setStatus("PAID");
                        b.setPaidAt(Instant.now());
                        bonuses.save(b);
                    });
                }
            }
        } else if ("FAILED".equals(newStatus)) {
            s.setFailureReason(referenceOrReason);
            s.setProcessedAt(Instant.now());
            ledger.release(s.getId());
        }
        settlements.save(s);
        audit.record(adminId, "SETTLEMENT_" + newStatus, "SETTLEMENT", id, old, newStatus, referenceOrReason);
        notifications.notify(s.getDriverUserId(), "SETTLEMENT_UPDATE", AuthService.params("message",
                "Settlement of Rs " + s.getAmount() + " is now " + newStatus + "."), "Settlement", "{message}");
        return s;
    }
}
