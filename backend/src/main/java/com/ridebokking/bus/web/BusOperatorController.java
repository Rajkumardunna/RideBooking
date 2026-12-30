package com.ridebokking.bus.web;

import com.ridebokking.bus.domain.*;
import com.ridebokking.bus.repo.BusRepositories.BookingRepository;
import com.ridebokking.bus.repo.BusRepositories.PricingRuleRepository;
import com.ridebokking.bus.service.*;
import com.ridebokking.common.ApiException;
import com.ridebokking.security.CurrentUser;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

/**
 * Operator web APIs. Every call works only on the caller's own operator (operator isolation):
 * the operator id always comes from the caller's staff record, never from the request.
 */
@RestController
@RequestMapping("/api/operator")
public class BusOperatorController {

    private final OperatorAccess access;
    private final OperatorService operators;
    private final InventoryService inventory;
    private final PricingService pricing;
    private final PricingRuleRepository rules;
    private final TripOpsService tripOps;
    private final CancellationService cancellations;
    private final BusBusinessService business;
    private final BookingRepository bookingRepo;
    private final BookingService bookings;
    @org.springframework.beans.factory.annotation.Autowired
    private SeatQuotaService quota;
    @org.springframework.beans.factory.annotation.Autowired
    private PartnerKeyService apiKeys;
    @org.springframework.beans.factory.annotation.Autowired
    private OperatorPlaceService places;

    public BusOperatorController(OperatorAccess access, OperatorService operators, InventoryService inventory, PricingService pricing,
                                 PricingRuleRepository rules, TripOpsService tripOps, CancellationService cancellations,
                                 BusBusinessService business, BookingRepository bookingRepo, BookingService bookings) {
        this.access = access;
        this.operators = operators;
        this.inventory = inventory;
        this.pricing = pricing;
        this.rules = rules;
        this.tripOps = tripOps;
        this.cancellations = cancellations;
        this.business = business;
        this.bookingRepo = bookingRepo;
        this.bookings = bookings;
    }

    private OperatorAccess.Ctx ctx(String... roles) { return access.require(CurrentUser.id(), roles); }

    @GetMapping("/me")
    public Map<String, Object> me() {
        OperatorAccess.Ctx c = ctx(OperatorAccess.ANY);
        return Map.of("operator", c.operator(), "staffRole", c.staffRole());
    }

    public record ProfileRequest(String contactPhone, String email, Boolean supportsTransfer) {}

    @PutMapping("/profile")
    public BusOperator profile(@RequestBody ProfileRequest r) {
        return operators.updateProfile(ctx(OperatorAccess.OWNER), r.contactPhone(), r.email(), r.supportsTransfer());
    }

    // ---- staff ----
    @GetMapping("/staff")
    public List<OperatorService.StaffView> staff() { return operators.listStaff(ctx(OperatorAccess.MANAGE).operatorId()); }

    public record StaffRequest(String phone, String staffRole) {}

    @PostMapping("/staff")
    public OperatorService.StaffView addStaff(@RequestBody StaffRequest r) { return operators.addStaff(ctx(OperatorAccess.MANAGE), r.phone(), r.staffRole()); }

    @DeleteMapping("/staff/{staffId}")
    public Map<String, Object> removeStaff(@PathVariable Long staffId) {
        operators.removeStaff(ctx(OperatorAccess.MANAGE), staffId);
        return Map.of("removed", true);
    }

    // ---- fleet ----
    @GetMapping("/layouts")
    public List<InventoryService.LayoutView> layouts() { return inventory.layouts(ctx(OperatorAccess.ANY).operatorId()); }

    @PostMapping("/layouts")
    public InventoryService.LayoutView createLayout(@RequestBody InventoryService.LayoutRequest r) {
        OperatorAccess.Ctx c = ctx(OperatorAccess.MANAGE);
        return inventory.createLayout(c.operatorId(), r, c.userId());
    }

    @GetMapping("/buses")
    public List<Bus> buses() { return inventory.buses(ctx(OperatorAccess.ANY).operatorId()); }

    @PostMapping("/buses")
    public Bus addBus(@RequestBody InventoryService.BusRequest r) {
        OperatorAccess.Ctx c = ctx(OperatorAccess.MANAGE);
        return inventory.saveBus(c.operatorId(), null, r, c.userId());
    }

    @PutMapping("/buses/{busId}")
    public Bus updateBus(@PathVariable Long busId, @RequestBody InventoryService.BusRequest r) {
        OperatorAccess.Ctx c = ctx(OperatorAccess.MANAGE);
        return inventory.saveBus(c.operatorId(), busId, r, c.userId());
    }

    @GetMapping("/routes")
    public List<InventoryService.RouteView> routes() { return inventory.routes(ctx(OperatorAccess.ANY).operatorId()); }

    @PostMapping("/routes")
    public InventoryService.RouteView addRoute(@RequestBody InventoryService.RouteRequest r) {
        OperatorAccess.Ctx c = ctx(OperatorAccess.MANAGE);
        return inventory.createRoute(c.operatorId(), r, c.userId());
    }

    public record RouteActiveRequest(boolean active, String reason) {}

    /** Turns a route off (no new trips) or on again. Already scheduled trips are kept. */
    @PutMapping("/routes/{routeId}/active")
    public BusRoute routeActive(@PathVariable Long routeId, @RequestBody RouteActiveRequest r) {
        return inventory.setRouteActive(ctx(OperatorAccess.MANAGE), routeId, r.active(), r.reason());
    }

    // ---- seats sold on RideBooking vs. the operator's own website / counter ----

    /** Which seats of this bus are sold on RideBooking (null = all). applyToTrips also changes its upcoming trips' free seats. */
    @PutMapping("/buses/{busId}/app-seats")
    public SeatQuotaService.QuotaResult appSeats(@PathVariable Long busId, @RequestBody SeatQuotaService.QuotaRequest r) {
        return quota.setQuota(ctx(OperatorAccess.MANAGE), busId, r);
    }

    @GetMapping("/trips/{tripId}/seats")
    public List<SeatQuotaService.SeatRow> tripSeats(@PathVariable Long tripId) {
        return quota.seatRows(ctx(OperatorAccess.BOOKINGS).operatorId(), tripId);
    }

    @PostMapping("/trips/{tripId}/seats/hold")
    public SeatQuotaService.HoldResult holdSeats(@PathVariable Long tripId, @RequestBody SeatQuotaService.HoldRequest r) {
        OperatorAccess.Ctx c = ctx(OperatorAccess.BOOKINGS);
        return quota.hold(c.operatorId(), tripId, r, c.userId(), "portal");
    }

    @PostMapping("/trips/{tripId}/seats/release")
    public SeatQuotaService.HoldResult releaseSeats(@PathVariable Long tripId, @RequestBody SeatQuotaService.SeatsRequest r) {
        OperatorAccess.Ctx c = ctx(OperatorAccess.BOOKINGS);
        return quota.release(c.operatorId(), tripId, r, c.userId(), "portal");
    }

    /** Any town or village for a route's start or end: reused if it is already a RideBooking city, otherwise added (bus only). */
    @PostMapping("/places")
    public com.ridebokking.geo.City place(@RequestBody OperatorPlaceService.PlaceRequest r) { return places.findOrAdd(ctx(OperatorAccess.MANAGE), r); }

    // ---- Partner API keys (owner only) ----
    @GetMapping("/api-keys")
    public List<OperatorApiKey> apiKeys() { return apiKeys.list(ctx(OperatorAccess.OWNER).operatorId()); }

    public record ApiKeyRequest(String name) {}

    @PostMapping("/api-keys")
    public PartnerKeyService.NewKey createApiKey(@RequestBody ApiKeyRequest r) { return apiKeys.create(ctx(OperatorAccess.OWNER), r.name()); }

    @DeleteMapping("/api-keys/{keyId}")
    public OperatorApiKey revokeApiKey(@PathVariable Long keyId) { return apiKeys.revoke(ctx(OperatorAccess.OWNER), keyId); }

    // ---- trips ----
    @GetMapping("/trips")
    public List<BusTrip> trips(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return inventory.operatorTrips(ctx(OperatorAccess.ANY).operatorId(), from, to);
    }

    @PostMapping("/trips")
    public BusTrip addTrip(@RequestBody InventoryService.TripRequest r) { return inventory.createTrip(ctx(OperatorAccess.MANAGE), r); }

    /** Edit a scheduled trip: fare any time; departure only while no seat is held or booked. */
    @PutMapping("/trips/{tripId}")
    public BusTrip updateTrip(@PathVariable Long tripId, @RequestBody InventoryService.TripUpdateRequest r) {
        return inventory.updateTrip(ctx(OperatorAccess.MANAGE), tripId, r);
    }

    /** Publish (customers can find and book it) or unpublish (hidden; existing bookings stay). */
    @PostMapping("/trips/{tripId}/publish")
    public BusTrip publishTrip(@PathVariable Long tripId, @RequestBody InventoryService.PublishRequest r) {
        return inventory.setPublished(ctx(OperatorAccess.MANAGE), tripId, r);
    }

    @PostMapping("/trips/bulk")
    public List<BusTrip> addTrips(@RequestBody InventoryService.BulkTripRequest r) { return inventory.createTrips(ctx(OperatorAccess.MANAGE), r); }

    @GetMapping("/trips/{tripId}/passengers")
    public List<TripOpsService.PassengerRow> passengers(@PathVariable Long tripId) { return tripOps.passengerList(ctx(OperatorAccess.ANY), tripId); }

    @PostMapping("/trips/{tripId}/status")
    public BusTrip status(@PathVariable Long tripId, @RequestBody TripOpsService.StatusRequest r) {
        return tripOps.updateStatus(ctx(OperatorAccess.ANY), tripId, r);
    }

    public record LocationRequest(double lat, double lng) {}

    @PostMapping("/trips/{tripId}/location")
    public Map<String, Object> location(@PathVariable Long tripId, @RequestBody LocationRequest r) {
        BusTrip t = tripOps.updateLocation(ctx(OperatorAccess.ANY), tripId, r.lat(), r.lng());
        return Map.of("tripId", t.getId(), "updatedAt", t.getLocationUpdatedAt());
    }

    public record ReasonRequest(String reason) {}

    @PostMapping("/trips/{tripId}/cancel")
    public Map<String, Object> cancelTrip(@PathVariable Long tripId, @RequestBody ReasonRequest r) {
        return cancellations.operatorCancelTrip(ctx(OperatorAccess.MANAGE), tripId, r.reason());
    }

    // ---- boarding ----
    /**
     * seats + preview are for a booking QR only: preview=true lists the seats without boarding anyone (staff then picks);
     * seats = seat numbers to board now (null or empty = every valid seat, the default).
     */
    public record ScanRequest(Long tripId, String qr, java.util.List<String> seats, Boolean preview) {}

    @PostMapping("/boarding/scan")
    public TripOpsService.ScanResult scan(@RequestBody ScanRequest r) { return tripOps.scan(ctx(OperatorAccess.BOARDING), r.tripId(), r.qr(), r.seats(), Boolean.TRUE.equals(r.preview())); }

    // ---- bookings ----
    @GetMapping("/bookings")
    public Page<BookingService.BookingView> bookings(@RequestParam(required = false) String status, @RequestParam(required = false) String ref,
                                                     @RequestParam(defaultValue = "0") int page) {
        OperatorAccess.Ctx c = ctx(OperatorAccess.BOOKINGS);
        return bookingRepo.adminSearch(status, ref, true, c.operatorId(), PageRequest.of(page, 30)).map(b -> bookings.view(b, null));
    }

    // ---- pricing and cancellation policy ----
    @GetMapping("/pricing-rules")
    public List<PricingRule> pricingRules() { return rules.findByOperatorIdOrderByIdDesc(ctx(OperatorAccess.ANY).operatorId()); }

    @PostMapping("/pricing-rules")
    public PricingRule addRule(@RequestBody PricingService.RuleRequest r) {
        OperatorAccess.Ctx c = ctx(OperatorAccess.MANAGE);
        return pricing.save(new PricingRule(), r, c.operatorId(), c.userId());
    }

    @PutMapping("/pricing-rules/{id}")
    public PricingRule updateRule(@PathVariable Long id, @RequestBody PricingService.RuleRequest r) {
        OperatorAccess.Ctx c = ctx(OperatorAccess.MANAGE);
        PricingRule rule = rules.findById(id).filter(x -> c.operatorId().equals(x.getOperatorId())).orElseThrow(() -> ApiException.notFound("Pricing rule"));
        return pricing.save(rule, r, c.operatorId(), c.userId());
    }

    @GetMapping("/cancellation-policy")
    public List<CancellationRule> policy() { return inventory.tiers(ctx(OperatorAccess.ANY).operatorId()); }

    public record TiersRequest(List<InventoryService.Tier> tiers, String reason) {}

    @PutMapping("/cancellation-policy")
    public List<CancellationRule> setPolicy(@RequestBody TiersRequest r) {
        OperatorAccess.Ctx c = ctx(OperatorAccess.OWNER);
        return inventory.setTiers(c.operatorId(), r.tiers(), c.userId(), r.reason());
    }

    // ---- business ----
    @GetMapping("/analytics")
    public BusBusinessService.Analytics analytics(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return business.analytics(ctx(OperatorAccess.MANAGE).operatorId(), from, to);
    }

    @org.springframework.beans.factory.annotation.Autowired
    private com.ridebokking.launch.LaunchOffers launchOffers;

    /** The operator's own launch-offer months (no monthly fee), newest first. */
    @GetMapping("/launch-offer")
    public List<com.ridebokking.launch.LaunchOffers.GrantRow> launchOffer() {
        return launchOffers.grants(ctx(OperatorAccess.ANY).operatorId());
    }

    /** What RideBooking charges this operator (shown in the portal, so there are no surprises). */
    @GetMapping("/fees")
    public BusBusinessService.Fees fees() { return business.fees(ctx(OperatorAccess.ANY).operator()); }

    @GetMapping("/settlements")
    public List<OperatorSettlement> settlements() { return business.settlements(ctx(OperatorAccess.MANAGE).operatorId()); }
}
