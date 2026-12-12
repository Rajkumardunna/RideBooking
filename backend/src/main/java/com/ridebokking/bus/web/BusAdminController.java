package com.ridebokking.bus.web;

import com.ridebokking.bus.domain.*;
import com.ridebokking.bus.repo.BusRepositories.BookingRepository;
import com.ridebokking.bus.repo.BusRepositories.OperatorRepository;
import com.ridebokking.bus.repo.BusRepositories.PricingRuleRepository;
import com.ridebokking.bus.repo.BusRepositories.ResaleRepository;
import com.ridebokking.bus.repo.BusRepositories.RouteRepository;
import com.ridebokking.bus.repo.BusRepositories.StopRepository;
import com.ridebokking.geo.AdminScope;
import com.ridebokking.bus.service.*;
import com.ridebokking.common.ApiException;
import com.ridebokking.security.CurrentUser;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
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

    public BusAdminController(OperatorRepository operatorRepo, OperatorService operators, OfferService offers, PricingService pricing,
                              PricingRuleRepository rules, InventoryService inventory, BookingRepository bookingRepo, BookingService bookings,
                              CancellationService cancellations, BusBusinessService business, ResaleRepository resale,
                              RouteRepository routes, StopRepository stops, AdminScope scope) {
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
    @GetMapping("/operators")
    public List<BusOperator> operators(@RequestParam(required = false) String status) {
        return status == null ? operatorRepo.findAllByOrderByCreatedAtDesc() : operatorRepo.findByStatusOrderByCreatedAtDesc(status);
    }

    @GetMapping("/operators/{id}/staff")
    public List<OperatorService.StaffView> operatorStaff(@PathVariable Long id) { return operators.listStaff(id); }

    public record StatusRequest(String status, String reason) {}

    @PostMapping("/operators/{id}/status")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN')")
    public BusOperator operatorStatus(@PathVariable Long id, @RequestBody StatusRequest r) {
        return operators.setStatus(id, r.status(), r.reason(), CurrentUser.id());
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
        return bookingRepo.adminSearch(status, ref, operatorId != null, operatorId, PageRequest.of(page, 30)).map(b -> bookings.view(b, null));
    }

    @GetMapping("/bookings/{id}")
    public BookingService.BookingView booking(@PathVariable Long id) {
        return bookings.view(bookingRepo.findById(id).orElseThrow(() -> ApiException.notFound("Booking")), null);
    }

    public record OverrideRequest(List<Long> passengerIds, int refundPercent, String reason) {}

    @PostMapping("/bookings/{id}/cancel")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    public CancellationService.CancelResult cancelBooking(@PathVariable Long id, @RequestBody OverrideRequest r) {
        return cancellations.adminCancel(CurrentUser.id(), id, r.passengerIds(), r.refundPercent(), r.reason());
    }

    public record ReasonRequest(String reason) {}

    @PostMapping("/trips/{tripId}/cancel")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN')")
    public Map<String, Object> cancelTrip(@PathVariable Long tripId, @RequestBody ReasonRequest r) {
        return cancellations.adminCancelTrip(CurrentUser.id(), tripId, r.reason());
    }

    /** Resale listings: for one trip, or (without tripId) the newest 200 across all trips, optionally by status. */
    @GetMapping("/resale")
    public List<ResaleListing> resale(@RequestParam(required = false) Long tripId, @RequestParam(required = false) String status) {
        if (tripId != null) {
            return resale.findByTripIdAndStatusIn(tripId, List.of(ResaleListing.ACTIVE, ResaleListing.LOCKED, ResaleListing.SOLD,
                    ResaleListing.CANCELLED, ResaleListing.EXPIRED));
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

    // ---- analytics and settlements ----
    @GetMapping("/analytics")
    public List<BusBusinessService.Analytics> analytics(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return business.allOperators(from, to);
    }

    @GetMapping("/settlements")
    public List<OperatorSettlement> settlements(@RequestParam(required = false) Long operatorId) { return business.settlements(operatorId); }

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
    public BusBusinessService.Invoice invoice(@PathVariable Long id) { return business.invoice(id, CurrentUser.id(), true); }

    // ---- insurance partners (configuration only; insurance sale is BLOCKED until a real partner is integrated) ----
    @GetMapping("/insurance-partners")
    public List<InsurancePartner> insurers() { return business.insurers(); }

    @PostMapping("/insurance-partners")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public InsurancePartner addInsurer(@RequestBody BusBusinessService.InsuranceRequest r) { return business.saveInsurer(null, r, CurrentUser.id()); }
}
