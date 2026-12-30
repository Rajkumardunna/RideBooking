package com.ridebokking.driver;

import com.ridebokking.auth.AuthService;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.driver.DriverRepositories.*;
import com.ridebokking.notification.NotificationService;
import com.ridebokking.payment.Payment;
import com.ridebokking.payment.PaymentHandler;
import com.ridebokking.payment.PaymentService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Driver subscriptions (LocalRide only; FriendlyRide is free).
 * Everything is table/setting driven: plans (amount, duration, trial days) are Admin data, and
 * Admin can grant free access or a custom duration to one driver. No app rebuild is needed.
 */
@Service
public class SubscriptionService implements PaymentHandler {

    public static final String PURPOSE = "DRIVER_SUBSCRIPTION";

    private final SubscriptionPlanRepository plans;
    private final DriverSubscriptionRepository subs;
    private final DriverProfileRepository profiles;
    private final LedgerRepository ledger;
    private final PaymentService payments;
    private final SettingsService settings;
    private final AuditService audit;
    private final NotificationService notifications;
    @org.springframework.beans.factory.annotation.Autowired
    private com.ridebokking.launch.LaunchOffers launchOffers;

    public SubscriptionService(SubscriptionPlanRepository plans, DriverSubscriptionRepository subs, DriverProfileRepository profiles,
                               LedgerRepository ledger, PaymentService payments, SettingsService settings, AuditService audit,
                               NotificationService notifications) {
        this.plans = plans;
        this.subs = subs;
        this.profiles = profiles;
        this.ledger = ledger;
        this.payments = payments;
        this.settings = settings;
        this.audit = audit;
        this.notifications = notifications;
    }

    public Optional<DriverSubscription> active(Long driverId) {
        return subs.activeAt(driverId, Instant.now()).stream().findFirst();
    }

    public List<DriverSubscription> history(Long driverId) { return subs.findByDriverUserIdOrderByCreatedAtDesc(driverId); }

    public List<SubscriptionPlan> plansFor(String vehicleType) {
        return vehicleType == null ? plans.findAllByOrderByVehicleTypeAscAmountAsc().stream().filter(SubscriptionPlan::isActive).toList()
                : plans.findByVehicleTypeAndActiveTrueOrderByAmountAsc(vehicleType);
    }

    public List<SubscriptionPlan> allPlans() { return plans.findAllByOrderByVehicleTypeAscAmountAsc(); }

    /** New periods start when the current one ends, so renewing early never loses days. */
    private Instant nextStart(Long driverId) {
        Instant latest = subs.latestEnd(driverId);
        Instant now = Instant.now();
        return latest != null && latest.isAfter(now) ? latest : now;
    }

    @Transactional
    public Optional<DriverSubscription> startTrialIfEligible(Long driverId, String vehicleType) {
        if (vehicleType == null || !settings.getBool("driver.subscription.auto_trial", true)) return Optional.empty();
        DriverProfile p = profiles.findById(driverId).orElse(null);
        if (p == null || p.isTrialUsed()) return Optional.empty();
        SubscriptionPlan plan = plans.findByVehicleTypeAndActiveTrueOrderByAmountAsc(vehicleType).stream()
                .filter(x -> x.getTrialDays() > 0).findFirst().orElse(null);
        if (plan == null) return Optional.empty();
        DriverSubscription s = new DriverSubscription();
        s.setDriverUserId(driverId);
        s.setPlanId(plan.getId());
        s.setKind("TRIAL");
        s.setStatus("ACTIVE");
        s.setStartAt(nextStart(driverId));
        s.setEndAt(s.getStartAt().plus(Duration.ofDays(plan.getTrialDays())));
        s.setNote("Free trial");
        subs.save(s);
        p.setTrialUsed(true);
        profiles.save(p);
        notifications.notify(driverId, "SUBSCRIPTION_UPDATE", AuthService.params("message",
                "Your free trial of " + plan.getTrialDays() + " days has started."), "Subscription", "{message}");
        return Optional.of(s);
    }

    /**
     * Launch offer: free months for the first drivers, given once, when the driver AND a LocalRide vehicle are approved.
     * It replaces the plan's free trial, so while a spot is waiting for this driver the trial does not start.
     */
    @Transactional
    public void startFreePeriod(Long driverId, String vehicleType, boolean driverApproved, boolean vehicleApproved) {
        if (vehicleType != null && launchOffers.waitingForDriver(driverId)) {
            if (!driverApproved || !vehicleApproved) return;
            Instant start = nextStart(driverId);
            Optional<Instant> end = launchOffers.takeDriverSpot(driverId, vehicleType, start);
            if (end.isPresent()) {
                DriverSubscription s = new DriverSubscription();
                s.setDriverUserId(driverId);
                s.setKind("FREE_ACCESS");
                s.setStatus("ACTIVE");
                s.setStartAt(start);
                s.setEndAt(end.get());
                s.setNote("Launch offer");
                subs.save(s);
                profiles.findById(driverId).ifPresent(p -> { p.setTrialUsed(true); profiles.save(p); });
                notifications.notify(driverId, "SUBSCRIPTION_UPDATE", AuthService.params("message",
                        "Launch offer: your subscription is free until " + end.get().atZone(DriverService.IST).toLocalDate() + "."),
                        "Subscription", "{message}");
                return;
            }
        }
        startTrialIfEligible(driverId, vehicleType);
    }

    /** Driver starts a paid renewal. Completed by the payment provider callback (onSuccess). */
    @Transactional
    public Payment startPayment(Long driverId, Long planId, String method, String idempotencyKey) {
        DriverProfile p = profiles.findById(driverId).orElseThrow(() -> ApiException.badRequest("NOT_A_DRIVER", "Please start driver registration first"));
        if (!p.isApproved() && !DriverProfile.SUSPENDED.equals(p.getStatus())) throw ApiException.badRequest("DRIVER_NOT_APPROVED", "Your driver account is not approved yet");
        if ("CASH".equals(method)) throw ApiException.badRequest("PAYMENT_METHOD_DISABLED", "Subscriptions are paid online");
        SubscriptionPlan plan = plans.findById(planId).filter(SubscriptionPlan::isActive).orElseThrow(() -> ApiException.notFound("Plan"));
        DriverSubscription s = new DriverSubscription();
        s.setDriverUserId(driverId);
        s.setPlanId(plan.getId());
        s.setKind("PAID");
        s.setStatus("PENDING_PAYMENT");
        s.setAmount(plan.getAmount());
        subs.save(s);
        Payment pay = payments.create(driverId, PURPOSE, s.getId(), plan.getAmount(), method, idempotencyKey);
        if (!pay.getReferenceId().equals(s.getId())) {
            // Same Idempotency-Key used again: the first attempt's subscription is the real one.
            subs.delete(s);
        } else {
            s.setPaymentId(pay.getId());
        }
        return pay;
    }

    @Override public String purpose() { return PURPOSE; }

    @Override
    public boolean onSuccess(Payment payment) {
        DriverSubscription s = subs.findById(payment.getReferenceId()).orElse(null);
        if (s == null || !"PENDING_PAYMENT".equals(s.getStatus())) return s != null && "ACTIVE".equals(s.getStatus());
        SubscriptionPlan plan = plans.findById(s.getPlanId()).orElseThrow();
        s.setStatus("ACTIVE");
        s.setStartAt(nextStart(s.getDriverUserId()));
        s.setEndAt(s.getStartAt().plus(Duration.ofDays(plan.getDurationDays())));
        s.setPaymentId(payment.getId());
        subs.save(s);
        LedgerEntry e = new LedgerEntry();
        e.setDriverUserId(s.getDriverUserId());
        e.setEntryType("SUBSCRIPTION");
        e.setAmount(payment.getAmount().negate());
        e.setPaymentMode("ONLINE");
        e.setReference("SUB:" + s.getId());
        e.setNote("Subscription paid online (" + plan.getName() + ")");
        e.setSettleable(false); // already paid directly, not part of payouts
        ledger.save(e);
        notifications.notify(s.getDriverUserId(), "SUBSCRIPTION_UPDATE", AuthService.params("message",
                "Subscription active until " + s.getEndAt().atZone(DriverService.IST).toLocalDate() + "."), "Subscription", "{message}");
        return true;
    }

    @Override
    public void onFailure(Payment payment) {
        subs.findById(payment.getReferenceId()).filter(s -> "PENDING_PAYMENT".equals(s.getStatus())).ifPresent(s -> {
            s.setStatus("CANCELLED");
            s.setNote("Payment failed");
            subs.save(s);
        });
    }

    /** Admin: free access, or a custom duration for one driver. */
    @Transactional
    public DriverSubscription grant(Long driverId, String kind, int days, String note, Long adminId) {
        if (!List.of("FREE_ACCESS", "CUSTOM", "TRIAL").contains(kind)) throw ApiException.badRequest("INVALID_KIND", "Kind must be FREE_ACCESS, CUSTOM or TRIAL");
        if (days < 1 || days > 3660) throw ApiException.badRequest("INVALID_DAYS", "Days must be 1 to 3660");
        if (note == null || note.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason");
        profiles.findById(driverId).orElseThrow(() -> ApiException.notFound("Driver"));
        DriverSubscription s = new DriverSubscription();
        s.setDriverUserId(driverId);
        s.setKind(kind);
        s.setStatus("ACTIVE");
        s.setStartAt(nextStart(driverId));
        s.setEndAt(s.getStartAt().plus(Duration.ofDays(days)));
        s.setGrantedBy(adminId);
        s.setNote(note);
        subs.save(s);
        audit.record(adminId, "SUBSCRIPTION_GRANTED", "DRIVER", driverId, null, kind + " " + days + " days", note);
        notifications.notify(driverId, "SUBSCRIPTION_UPDATE", AuthService.params("message",
                "Admin gave you " + days + " days of " + kind.replace('_', ' ').toLowerCase() + "."), "Subscription", "{message}");
        return s;
    }

    @Transactional
    public DriverSubscription cancel(Long subId, String reason, Long adminId) {
        DriverSubscription s = subs.findById(subId).orElseThrow(() -> ApiException.notFound("Subscription"));
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason");
        String old = s.getStatus();
        s.setStatus("CANCELLED");
        s.setNote(reason);
        audit.record(adminId, "SUBSCRIPTION_CANCELLED", "SUBSCRIPTION", subId, old, "CANCELLED", reason);
        return subs.save(s);
    }

    @Transactional
    public SubscriptionPlan savePlan(Long id, String vehicleType, String name, BigDecimal amount, int durationDays, int trialDays,
                                     boolean active, String reason, Long adminId) {
        if (!Vehicle.LOCAL_TYPES.contains(vehicleType)) throw ApiException.badRequest("INVALID_VEHICLE_TYPE", "Plans are for BIKE, AUTO or CAB");
        if (amount == null || amount.signum() < 0) throw ApiException.badRequest("INVALID_AMOUNT", "Amount cannot be negative");
        if (durationDays < 1 || trialDays < 0) throw ApiException.badRequest("INVALID_DAYS", "Check duration and trial days");
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason");
        SubscriptionPlan p = id == null ? new SubscriptionPlan() : plans.findById(id).orElseThrow(() -> ApiException.notFound("Plan"));
        String old = id == null ? null : p.getName() + " " + p.getAmount() + "/" + p.getDurationDays() + "d trial " + p.getTrialDays() + " active=" + p.isActive();
        p.setVehicleType(vehicleType);
        p.setName(name);
        p.setAmount(amount);
        p.setDurationDays(durationDays);
        p.setTrialDays(trialDays);
        p.setActive(active);
        plans.save(p);
        audit.record(adminId, id == null ? "PLAN_CREATED" : "PLAN_UPDATED", "SUBSCRIPTION_PLAN", p.getId(), old,
                p.getName() + " " + p.getAmount() + "/" + p.getDurationDays() + "d trial " + p.getTrialDays() + " active=" + p.isActive(), reason);
        return p;
    }

    /** Hourly: reminders before the end, and expiry. An expired driver is taken offline. */
    @Scheduled(fixedDelay = 3600_000L, initialDelay = 90_000L)
    @Transactional
    public void scheduledExpiry() {
        runExpiry(Instant.now());
    }

    @Transactional
    public int runExpiry(Instant now) {
        int changed = 0;
        int days = settings.getInt("driver.subscription.notify_days_before", 3);
        for (DriverSubscription s : subs.findByStatusAndExpiryNotifiedFalseAndEndAtBefore("ACTIVE", now.plus(Duration.ofDays(days)))) {
            if (!s.getEndAt().isAfter(now)) continue;
            s.setExpiryNotified(true);
            subs.save(s);
            notifications.notify(s.getDriverUserId(), "SUBSCRIPTION_UPDATE", AuthService.params("message",
                    "Your subscription ends on " + s.getEndAt().atZone(DriverService.IST).toLocalDate() + ". Renew to keep receiving rides."),
                    "Subscription", "{message}");
            changed++;
        }
        for (DriverSubscription s : subs.findByStatusAndEndAtBefore("ACTIVE", now)) {
            s.setStatus("EXPIRED");
            subs.save(s);
            changed++;
            boolean stillActive = subs.activeAt(s.getDriverUserId(), now).stream().anyMatch(x -> !x.getId().equals(s.getId()));
            if (!stillActive) {
                profiles.findById(s.getDriverUserId()).filter(DriverProfile::isOnline).ifPresent(p -> {
                    if (settings.getBool("driver.subscription.required_for_localride", true)) {
                        p.setOnline(false);
                        profiles.save(p);
                    }
                });
                notifications.notify(s.getDriverUserId(), "SUBSCRIPTION_UPDATE", AuthService.params("message",
                        "Your subscription has ended. Renew to go online again."), "Subscription", "{message}");
            }
        }
        return changed;
    }
}
