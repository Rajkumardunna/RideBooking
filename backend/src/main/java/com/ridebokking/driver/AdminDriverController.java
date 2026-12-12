package com.ridebokking.driver;

import com.ridebokking.common.ApiException;
import com.ridebokking.driver.DriverRepositories.*;
import com.ridebokking.geo.AdminScope;
import com.ridebokking.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Admin: driver + vehicle verification, suspension, subscriptions, bonuses, settlements, ledger adjustments. */
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN','SUPPORT_ADMIN')")
public class AdminDriverController {

    private final DriverService drivers;
    private final SubscriptionService subscriptions;
    private final EarningsService earnings;
    private final VehicleRepository vehicles;
    private final VerificationDocumentRepository docs;
    private final DriverProfileRepository profiles;
    private final DriverSubscriptionRepository subs;
    private final BonusPlanRepository bonusPlans;
    private final DriverBonusRepository bonuses;
    private final SettlementRepository settlements;
    private final AdminScope scope;

    public AdminDriverController(DriverService drivers, SubscriptionService subscriptions, EarningsService earnings,
                                 VehicleRepository vehicles, VerificationDocumentRepository docs, DriverProfileRepository profiles,
                                 DriverSubscriptionRepository subs, BonusPlanRepository bonusPlans, DriverBonusRepository bonuses,
                                 SettlementRepository settlements, AdminScope scope) {
        this.drivers = drivers;
        this.subscriptions = subscriptions;
        this.earnings = earnings;
        this.vehicles = vehicles;
        this.docs = docs;
        this.profiles = profiles;
        this.subs = subs;
        this.bonusPlans = bonusPlans;
        this.bonuses = bonuses;
        this.settlements = settlements;
        this.scope = scope;
    }

    public record Decision(@NotBlank String decision, String note) {}
    public record Reason(@NotBlank String reason) {}
    public record Restriction(boolean localride, boolean friendlyride, @NotBlank String reason) {}
    public record Grant(@NotNull Long driverUserId, @NotBlank String kind, @Min(1) int days, @NotBlank String reason) {}
    public record PlanRequest(@NotBlank String vehicleType, @NotBlank String name, @NotNull BigDecimal amount,
                              @Min(1) int durationDays, @Min(0) int trialDays, boolean active, @NotBlank String reason) {}
    public record BonusPlanRequest(@NotBlank String vehicleType, Long cityId, @NotBlank String name, @Min(1) int rideTarget,
                                   @NotNull BigDecimal bonusAmount, BigDecimal minRating, @NotNull LocalDate validFrom,
                                   @NotNull LocalDate validTo, boolean active, @NotBlank String reason) {}
    public record Adjust(@NotNull BigDecimal amount, @NotBlank String reason) {}
    public record SettlementUpdate(@NotBlank String status, String referenceOrReason) {}
    public record RunSettlement(@NotBlank String cycle) {}

    // ---------- drivers ----------

    @GetMapping("/drivers")
    public Page<DriverProfile> drivers(@RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page) {
        return drivers.adminSearch(status, page);
    }

    @GetMapping("/drivers/{userId}")
    public DriverService.ProfileView driver(@PathVariable Long userId) { return drivers.adminView(userId); }

    @PostMapping("/drivers/{userId}/review")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN')")
    public DriverProfile review(@PathVariable Long userId, @Valid @RequestBody Decision d) {
        return drivers.reviewDriver(userId, d.decision(), d.note(), CurrentUser.id());
    }

    @PostMapping("/drivers/documents/{docId}/review")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN')")
    public VerificationDocument reviewDoc(@PathVariable Long docId, @Valid @RequestBody Decision d) {
        return drivers.reviewDocument(docId, d.decision(), d.note(), CurrentUser.id());
    }

    @GetMapping("/drivers/documents/{docId}/file")
    public ResponseEntity<Resource> docFile(@PathVariable Long docId) {
        return DriverController.fileResponse(drivers, drivers.documentForDownload(docId, CurrentUser.id(), true));
    }

    @GetMapping("/drivers/documents/pending")
    public Page<VerificationDocument> pendingDocs(@RequestParam(defaultValue = "0") int page) {
        var filter = scope.allowedCityIds();
        Page<VerificationDocument> p = docs.findByStatusOrderByCreatedAtAsc("SUBMITTED", PageRequest.of(page, 50));
        if (filter == null) return p;
        return new org.springframework.data.domain.PageImpl<>(p.getContent().stream()
                .filter(d -> profiles.findById(d.getUserId()).map(x -> filter.contains(x.getCityId())).orElse(false)).toList());
    }

    @PostMapping("/drivers/{userId}/suspend")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN','SUPPORT_ADMIN')")
    public DriverProfile suspend(@PathVariable Long userId, @Valid @RequestBody Reason r) { return drivers.suspend(userId, r.reason(), CurrentUser.id()); }

    @PostMapping("/drivers/{userId}/reinstate")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN')")
    public DriverProfile reinstate(@PathVariable Long userId, @Valid @RequestBody Reason r) { return drivers.reinstate(userId, r.reason(), CurrentUser.id()); }

    @PostMapping("/drivers/{userId}/restrictions")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN','SUPPORT_ADMIN')")
    public DriverProfile restrict(@PathVariable Long userId, @Valid @RequestBody Restriction r) {
        return drivers.restrict(userId, r.localride(), r.friendlyride(), r.reason(), CurrentUser.id());
    }

    @PostMapping("/drivers/{userId}/ledger-adjustment")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public LedgerEntry adjust(@PathVariable Long userId, @Valid @RequestBody Adjust a) { return earnings.adjust(userId, a.amount(), a.reason(), CurrentUser.id()); }

    @GetMapping("/drivers/{userId}/earnings")
    public EarningsService.Earnings driverEarnings(@PathVariable Long userId, @RequestParam(defaultValue = "MONTHLY") String period) {
        DriverProfile p = profiles.findById(userId).orElseThrow(() -> ApiException.notFound("Driver"));
        scope.checkCity(p.getCityId());
        return earnings.earnings(userId, period);
    }

    // ---------- vehicles ----------

    @GetMapping("/vehicles")
    public Page<Vehicle> vehicles(@RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page) {
        Page<Vehicle> p = status == null || status.isBlank() ? vehicles.findAllByOrderByCreatedAtDesc(PageRequest.of(page, 50))
                : vehicles.findByStatusOrderByCreatedAtDesc(status, PageRequest.of(page, 50));
        var filter = scope.allowedCityIds();
        if (filter == null) return p;
        return new org.springframework.data.domain.PageImpl<>(p.getContent().stream()
                .filter(v -> profiles.findById(v.getOwnerUserId()).map(x -> filter.contains(x.getCityId())).orElse(false)).toList());
    }

    @GetMapping("/vehicles/{id}")
    public Map<String, Object> vehicle(@PathVariable Long id) {
        Vehicle v = vehicles.findById(id).orElseThrow(() -> ApiException.notFound("Vehicle"));
        profiles.findById(v.getOwnerUserId()).ifPresent(p -> scope.checkCity(p.getCityId()));
        List<VerificationDocument> vd = docs.findByOwnerTypeAndOwnerIdOrderByCreatedAtDesc("VEHICLE", id);
        java.time.LocalDate today = java.time.LocalDate.now(DriverService.IST);
        return Map.of("vehicle", v, "documents", vd, "missing", drivers.missingForVehicle(v),
                "requirements", drivers.neededForVehicle(v).stream().map(t -> DriverService.requirement("VEHICLE", id, t, vd, today)).toList());
    }

    @PostMapping("/vehicles/{id}/review")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN')")
    public Vehicle reviewVehicle(@PathVariable Long id, @Valid @RequestBody Decision d) {
        return drivers.reviewVehicle(id, d.decision(), d.note(), CurrentUser.id());
    }

    // ---------- subscriptions ----------

    @GetMapping("/subscriptions/plans")
    public List<SubscriptionPlan> plans() { return subscriptions.allPlans(); }

    @PostMapping("/subscriptions/plans")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public SubscriptionPlan createPlan(@Valid @RequestBody PlanRequest r) {
        return subscriptions.savePlan(null, r.vehicleType(), r.name(), r.amount(), r.durationDays(), r.trialDays(), r.active(), r.reason(), CurrentUser.id());
    }

    @PutMapping("/subscriptions/plans/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public SubscriptionPlan updatePlan(@PathVariable Long id, @Valid @RequestBody PlanRequest r) {
        return subscriptions.savePlan(id, r.vehicleType(), r.name(), r.amount(), r.durationDays(), r.trialDays(), r.active(), r.reason(), CurrentUser.id());
    }

    @GetMapping("/subscriptions")
    public Page<DriverSubscription> allSubs(@RequestParam(defaultValue = "0") int page) { return subs.findAllByOrderByCreatedAtDesc(PageRequest.of(page, 50)); }

    @GetMapping("/subscriptions/driver/{userId}")
    public List<DriverSubscription> driverSubs(@PathVariable Long userId) {
        profiles.findById(userId).ifPresent(p -> scope.checkCity(p.getCityId()));
        return subscriptions.history(userId);
    }

    @PostMapping("/subscriptions/grant")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public DriverSubscription grant(@Valid @RequestBody Grant g) {
        return subscriptions.grant(g.driverUserId(), g.kind(), g.days(), g.reason(), CurrentUser.id());
    }

    @PostMapping("/subscriptions/{id}/cancel")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public DriverSubscription cancelSub(@PathVariable Long id, @Valid @RequestBody Reason r) { return subscriptions.cancel(id, r.reason(), CurrentUser.id()); }

    // ---------- bonuses ----------

    @GetMapping("/bonuses/plans")
    public List<BonusPlan> bonusPlans() {
        var filter = scope.allowedCityIds();
        return bonusPlans.findAllByOrderByValidFromDesc().stream().filter(p -> filter == null || (p.getCityId() != null && filter.contains(p.getCityId()))).toList();
    }

    @PostMapping("/bonuses/plans")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN')")
    public BonusPlan createBonusPlan(@Valid @RequestBody BonusPlanRequest r) {
        return earnings.saveBonusPlan(null, r.vehicleType(), r.cityId(), r.name(), r.rideTarget(), r.bonusAmount(), r.minRating(),
                r.validFrom(), r.validTo(), r.active(), r.reason(), CurrentUser.id());
    }

    @PutMapping("/bonuses/plans/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN')")
    public BonusPlan updateBonusPlan(@PathVariable Long id, @Valid @RequestBody BonusPlanRequest r) {
        BonusPlan existing = bonusPlans.findById(id).orElseThrow(() -> ApiException.notFound("Bonus plan"));
        if (existing.getCityId() != null) scope.checkCity(existing.getCityId());
        return earnings.saveBonusPlan(id, r.vehicleType(), r.cityId(), r.name(), r.rideTarget(), r.bonusAmount(), r.minRating(),
                r.validFrom(), r.validTo(), r.active(), r.reason(), CurrentUser.id());
    }

    @PostMapping("/bonuses/plans/{id}/evaluate")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN')")
    public List<DriverBonus> evaluate(@PathVariable Long id) { return earnings.evaluate(id); }

    @GetMapping("/bonuses/plans/{id}/drivers")
    public List<DriverBonus> planDrivers(@PathVariable Long id) { return bonuses.findByPlanIdOrderByRidesCountedDesc(id); }

    @PostMapping("/bonuses/{bonusId}/approve")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public DriverBonus approve(@PathVariable Long bonusId, @RequestBody(required = false) Decision d) {
        return earnings.decideBonus(bonusId, true, d == null ? null : d.note(), CurrentUser.id());
    }

    @PostMapping("/bonuses/{bonusId}/reject")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public DriverBonus reject(@PathVariable Long bonusId, @Valid @RequestBody Reason r) {
        return earnings.decideBonus(bonusId, false, r.reason(), CurrentUser.id());
    }

    // ---------- settlements ----------

    @GetMapping("/settlements")
    public Page<Settlement> settlements(@RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page) {
        Page<Settlement> p = status == null || status.isBlank() ? settlements.findAllByOrderByCreatedAtDesc(PageRequest.of(page, 50))
                : settlements.findByStatusOrderByCreatedAtDesc(status, PageRequest.of(page, 50));
        var filter = scope.allowedCityIds();
        if (filter == null) return p;
        return new org.springframework.data.domain.PageImpl<>(p.getContent().stream()
                .filter(s -> profiles.findById(s.getDriverUserId()).map(x -> filter.contains(x.getCityId())).orElse(false)).toList());
    }

    @PostMapping("/settlements/run")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public List<Settlement> run(@Valid @RequestBody RunSettlement r) {
        if (!List.of("DAILY", "WEEKLY", "MONTHLY").contains(r.cycle())) throw ApiException.badRequest("INVALID_CYCLE", "Choose DAILY, WEEKLY or MONTHLY");
        return earnings.generate(r.cycle(), Instant.now());
    }

    @PostMapping("/settlements/{id}/status")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Settlement updateSettlement(@PathVariable Long id, @Valid @RequestBody SettlementUpdate u) {
        return earnings.updateSettlement(id, u.status(), u.referenceOrReason(), CurrentUser.id());
    }
}
