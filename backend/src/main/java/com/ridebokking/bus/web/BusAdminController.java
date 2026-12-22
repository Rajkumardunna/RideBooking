package com.ridebokking.bus.web;

import com.ridebokking.bus.domain.*;
import com.ridebokking.bus.repo.BusRepositories.BookingRepository;
import com.ridebokking.bus.repo.BusRepositories.OperatorRepository;
import com.ridebokking.bus.repo.BusRepositories.PricingRuleRepository;
import com.ridebokking.bus.repo.BusRepositories.ResaleRepository;
import com.ridebokking.bus.repo.BusRepositories.RouteRepository;
import com.ridebokking.bus.repo.BusRepositories.StopRepository;
import com.ridebokking.bus.repo.BusRepositories.TripRepository;
import com.ridebokking.geo.AdminScope;
import com.ridebokking.bus.service.*;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.security.CurrentUser;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** BookTheBus Admin APIs. Sensitive changes need a reason and are written to the audit log. */
@RestController
@RequestMapping("/api/admin/bus")
public class BusAdminController {

    private final OperatorRepository operatorRepo;
    private final OperatorService operators;
    private final OfferService offers;
    private final PricingService pricing;
    private final PricingRuleRepository rules;
    private final InventoryService inventory;
    private final BookingRepository bookingRepo;
    private final BookingService bookings;
    private final CancellationService cancellations;
    private final BusBusinessService business;
    private final ResaleRepository resale;
    private final RouteRepository routes;
    private final StopRepository stops;
    private final AdminScope scope;
    @org.springframework.beans.factory.annotation.Autowired
    private TripRepository tripRepo;
    private final SettingsService settings;

    /** Super Admin switch (System Configuration, BUS): may City Admins approve/reject operators of their cities? */
    public static final String CITY_ADMIN_APPROVAL_KEY = "bus.operator_approval.city_admin";

    public BusAdminController(OperatorRepository operatorRepo, OperatorService operators, OfferService offers, PricingService pricing,
                              PricingRuleRepository rules, InventoryService inventory, BookingRepository bookingRepo, BookingService bookings,
                              CancellationService cancellations, BusBusinessService business, ResaleRepository resale,
                              RouteRepository routes, StopRepository stops, AdminScope scope, SettingsService settings) {
        this.settings = settings;
        this.routes = routes;
        this.stops = stops;
        this.scope = scope;
        this.operatorRepo = operatorRepo;
        this.operators = operators;
        this.offers = offers;
        this.pricing = pricing;
        this.rules = rules;
        this.inventory = inventory;
        this.bookingRepo = bookingRepo;
        this.bookings = bookings;
        this.cancellations = cancellations;
        this.business = business;
        this.resale = resale;
    }

    // ---- operators ----
    /** City-limited admins (City Admin, Support Admin with cities) see only operators based in their cities. */
    @GetMapping("/operators")
    public List<BusOperator> operators(@RequestParam(required = false) String status) {
        List<Long> cities = scope.cityFilter();
        List<BusOperator> all = status == null || status.isBlank() ? operatorRepo.findAllByOrderByCreatedAtDesc()
                : operatorRepo.findByStatusOrderByCreatedAtDesc(status.trim().toUpperCase());
        return cities == null ? all : all.stream().filter(o -> o.getBaseCityId() != null && cities.contains(o.getBaseCityId())).toList();
    }

    @GetMapping("/operators/{id}/staff")
    public List<OperatorService.StaffView> operatorStaff(@PathVariable Long id) {
        scope.checkCity(operatorOrThrow(id).getBaseCityId());
        return operators.listStaff(id);
    }

    public record StatusRequest(String status, String reason) {}

    public record ApprovalPolicy(boolean cityAdminCanApprove) {}

    /** Lets the admin portal show or hide Approve / Reject for City Admin. */
    @GetMapping("/operators/approval-policy")
    public ApprovalPolicy approvalPolicy() { return new ApprovalPolicy(settings.getBool(CITY_ADMIN_APPROVAL_KEY, true)); }

    /**
     * Super Admin: any status change. City Admin: approve or reject operators based in their own cities
     * (see OperatorService.cityAdminMayChange); suspend and reinstate stay with Super Admin.
     */
    @PostMapping("/operators/{id}/status")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN')")
    public BusOperator operatorStatus(@PathVariable Long id, @RequestBody StatusRequest r) {
        if (!CurrentUser.require().has(com.ridebokking.user.Role.SUPER_ADMIN)) {
            if (!settings.getBool(CITY_ADMIN_APPROVAL_KEY, true)) {
                throw ApiException.forbidden("Super Admin has turned off operator approval by City Admin");
            }
            BusOperator op = operatorOrThrow(id);
            scope.checkCity(op.getBaseCityId());
            String next = r.status() == null ? null : r.status().trim().toUpperCase();
            if (!op.getStatus().equals(next) && !OperatorService.cityAdminMayChange(op.getStatus(), next)) {
                throw ApiException.forbidden("Only Super Admin can suspend or reinstate a bus operator");
            }
        }
        return operators.setStatus(id, r.status() == null ? null : r.status().trim().toUpperCase(), r.reason(), CurrentUser.id());
    }

    public record CityRequest(Long cityId, String reason) {}

    /** Super Admin sets the operator's base city (needed for older operators that have none). */
    @PutMapping("/operators/{id}/city")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public BusOperator operatorCity(@PathVariable Long id, @RequestBody CityRequest r) {
        return operators.setBaseCity(id, r.cityId(), r.reason(), CurrentUser.id());
    }

    public record CommissionRequest(java.math.BigDecimal percent, String reason) {}

    /** Super Admin: this operator's own commission % (null = system rate bus.commission.percent). */
    @PutMapping("/operators/{id}/commission")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public BusOperator operatorCommission(@PathVariable Long id, @RequestBody CommissionRequest r) {
        return business.setCommission(id, r.percent(), r.reason(), CurrentUser.id());
    }

    public record OwnGstRequest(boolean chargesOwnGst, String reason) {}

    /** Super Admin: true = the operator charges its own GST, so RideBooking adds no ticket GST on its buses. */
    @PutMapping("/operators/{id}/own-gst")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public BusOperator operatorOwnGst(@PathVariable Long id, @RequestBody OwnGstRequest r) {
        return business.setChargesOwnGst(id, r.chargesOwnGst(), r.reason(), CurrentUser.id());
    }

    private BusOperator operatorOrThrow(Long id) {
        return operatorRepo.findById(id).orElseThrow(() -> ApiException.notFound("Operator"));
    }

    // ---- offers ----
    @GetMapping("/offers")
    public List<BusOffer> offers() { return offers.all(); }

    @PostMapping("/offers")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public BusOffer createOffer(@RequestBody OfferService.OfferRequest r) { return offers.save(null, r, CurrentUser.id()); }

    @PutMapping("/offers/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public BusOffer updateOffer(@PathVariable Long id, @RequestBody OfferService.OfferRequest r) { return offers.save(id, r, CurrentUser.id()); }

    // ---- pricing (platform rules; multiplier limits are settings bus.pricing.*) ----
    @GetMapping("/pricing-rules")
    public List<PricingRule> pricingRules() { return rules.findAllByOrderByIdDesc(); }

    @PostMapping("/pricing-rules")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public PricingRule addRule(@RequestBody PricingService.RuleRequest r) { return pricing.save(new PricingRule(), r, null, CurrentUser.id()); }

    @PutMapping("/pricing-rules/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public PricingRule updateRule(@PathVariable Long id, @RequestBody PricingService.RuleRequest r) {
        PricingRule rule = rules.findById(id).orElseThrow(() -> ApiException.notFound("Pricing rule"));
        return pricing.save(rule, r, rule.getOperatorId(), CurrentUser.id());
    }

    // ---- platform cancellation policy ----
    @GetMapping("/cancellation-policy")
    public List<CancellationRule> policy() { return inventory.tiers(null); }

    public record TiersRequest(List<InventoryService.Tier> tiers, String reason) {}

    @PutMapping("/cancellation-policy")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public List<CancellationRule> setPolicy(@RequestBody TiersRequest r) { return inventory.setTiers(null, r.tiers(), CurrentUser.id(), r.reason()); }

    // ---- bookings ----
    @GetMapping("/bookings")
    public Page<BookingService.BookingView> bookings(@RequestParam(required = false) String status, @RequestParam(required = false) String ref,
                                                     @RequestParam(required = false) Long operatorId, @RequestParam(defaultValue = "0") int page) {
        return bookingRepo.adminSearchInCities(status, ref, operatorId != null, operatorId, !scope.isCityLimited(), scope.queryCities(),
                PageRequest.of(page, 30)).map(b -> bookings.view(b, null));
    }

    @GetMapping("/bookings/{id}")
    public BookingService.BookingView booking(@PathVariable Long id) {
        BusBooking b = bookingRepo.findById(id).orElseThrow(() -> ApiException.notFound("Booking"));
        checkTripCity(b.getTripId());
        return bookings.view(b, null);
    }

    public record OverrideRequest(List<Long> passengerIds, int refundPercent, String reason) {}

    @PostMapping("/bookings/{id}/cancel")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    public CancellationService.CancelResult cancelBooking(@PathVariable Long id, @RequestBody OverrideRequest r) {
        checkTripCity(bookingRepo.findById(id).orElseThrow(() -> ApiException.notFound("Booking")).getTripId());
        return cancellations.adminCancel(CurrentUser.id(), id, r.passengerIds(), r.refundPercent(), r.reason());
    }

    public record ReasonRequest(String reason) {}

    @PostMapping("/trips/{tripId}/cancel")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN')")
    public Map<String, Object> cancelTrip(@PathVariable Long tripId, @RequestBody ReasonRequest r) {
        checkTripCity(tripId);
        return cancellations.adminCancelTrip(CurrentUser.id(), tripId, r.reason());
    }

    /** City rule for cancelling: a city-limited admin may only cancel trips whose route starts or ends in one of their cities. */
    private void checkTripCity(Long tripId) {
        List<Long> cities = scope.cityFilter();
        if (cities == null) return;
        BusTrip trip = tripRepo.findById(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        BusRoute route = routes.findById(trip.getRouteId()).orElse(null);
        if (route == null || !(cities.contains(route.getFromCityId()) || cities.contains(route.getToCityId()))) {
            throw ApiException.forbidden("This trip is not in your cities");
        }
    }

    /** Resale listings: for one trip, or (without tripId) the newest 200 across all trips, optionally by status. */
    @GetMapping("/resale")
    public List<ResaleListing> resale(@RequestParam(required = false) Long tripId, @RequestParam(required = false) String status) {
        if (tripId != null) {
            checkTripCity(tripId);
            return resale.findByTripIdAndStatusIn(tripId, List.of(ResaleListing.ACTIVE, ResaleListing.LOCKED, ResaleListing.SOLD,
                    ResaleListing.CANCELLED, ResaleListing.EXPIRED));
        }
        if (scope.isCityLimited()) {
            return resale.newestInCities(status == null || status.isBlank() ? null : status.trim().toUpperCase(), scope.queryCities(), PageRequest.of(0, 200));
        }
        return status == null || status.isBlank() ? resale.findTop200ByOrderByCreatedAtDesc()
                : resale.findTop200ByStatusOrderByCreatedAtDesc(status.trim().toUpperCase());
    }

    // ---- routes (read-only overview of all operators' routes) ----
    public record RouteView(BusRoute route, String operatorName, List<RouteStop> stops) {}

    /** All operators' routes with stops. City Admin sees only routes that start or end in an assigned city. */
    @GetMapping("/routes")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN')")
    public List<RouteView> routes(@RequestParam(required = false) Long operatorId) {
        List<Long> cities = scope.cityFilter();
        Map<Long, String> names = new java.util.HashMap<>();
        operatorRepo.findAll().forEach(o -> names.put(o.getId(), o.getName()));
        return (operatorId == null ? routes.findAll() : routes.findByOperatorIdOrderByIdAsc(operatorId)).stream()
                .filter(r -> cities == null || cities.contains(r.getFromCityId()) || cities.contains(r.getToCityId()))
                .sorted(java.util.Comparator.comparing(BusRoute::getId))
                .map(r -> new RouteView(r, names.get(r.getOperatorId()), stops.findByRouteIdOrderByMinutesFromStartAsc(r.getId())))
                .toList();
    }

    /** Operators whose base city is one of the admin's cities (same rule as the operator list); null = all operators. */
    private Set<Long> myOperatorIds() {
        List<Long> cities = scope.cityFilter();
        if (cities == null) return null;
        return operatorRepo.findAllByOrderByCreatedAtDesc().stream()
                .filter(o -> o.getBaseCityId() != null && cities.contains(o.getBaseCityId()))
                .map(BusOperator::getId).collect(java.util.stream.Collectors.toSet());
    }

    // ---- analytics and settlements ----
    @GetMapping("/analytics")
    public List<BusBusinessService.Analytics> analytics(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        Set<Long> mine = myOperatorIds();
        return business.allOperators(from, to).stream().filter(a -> mine == null || mine.contains(a.operatorId())).toList();
    }

    /** Convenience fee + GST collected by RideBooking on bus tickets (Super Admin). Dates are IST, default this month. */
    @GetMapping("/fee-report")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public BusBusinessService.FeeReport feeReport(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return business.feeReport(from, to);
    }

    @GetMapping("/settlements")
    public List<OperatorSettlement> settlements(@RequestParam(required = false) Long operatorId) {
        Set<Long> mine = myOperatorIds();
        return business.settlements(operatorId).stream().filter(s -> mine == null || mine.contains(s.getOperatorId())).toList();
    }

    public record SettlementRequest(Long operatorId, @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {}

    @PostMapping("/settlements")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public OperatorSettlement generate(@RequestBody SettlementRequest r) { return business.generate(r.operatorId(), r.from(), r.to(), CurrentUser.id()); }

    public record SettlementStatusRequest(String status, String note) {}

    @PostMapping("/settlements/{id}/status")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public OperatorSettlement settlementStatus(@PathVariable Long id, @RequestBody SettlementStatusRequest r) {
        return business.setSettlementStatus(id, r.status(), r.note(), CurrentUser.id());
    }

    // ---- corporate ----
    @GetMapping("/corporate")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    public List<CorporateAccount> corporates() { return business.corporates(); }

    @PostMapping("/corporate")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public CorporateAccount createCorporate(@RequestBody BusBusinessService.CorporateRequest r) { return business.saveCorporate(null, r, CurrentUser.id()); }

    @PutMapping("/corporate/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public CorporateAccount updateCorporate(@PathVariable Long id, @RequestBody BusBusinessService.CorporateRequest r) {
        return business.saveCorporate(id, r, CurrentUser.id());
    }

    public record MemberRequest(String phone, String role) {}

    @PostMapping("/corporate/{id}/members")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public CorporateMember addMember(@PathVariable Long id, @RequestBody MemberRequest r) { return business.addMember(id, r.phone(), r.role(), CurrentUser.id()); }

    @GetMapping("/corporate/{id}/invoice")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    public BusBusinessService.Invoice invoice(@PathVariable Long id) { return business.invoice(id, CurrentUser.id(), true); }

    // ---- insurance partners (configuration only; insurance sale is BLOCKED until a real partner is integrated) ----
    @GetMapping("/insurance-partners")
    public List<InsurancePartner> insurers() { return business.insurers(); }

    @PostMapping("/insurance-partners")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public InsurancePartner addInsurer(@RequestBody BusBusinessService.InsuranceRequest r) { return business.saveInsurer(null, r, CurrentUser.id()); }
}
