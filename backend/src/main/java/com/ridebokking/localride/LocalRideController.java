package com.ridebokking.localride;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.geo.AdminScope;
import com.ridebokking.localride.LocalRideRepositories.*;
import com.ridebokking.payment.Payment;
import com.ridebokking.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** LocalRide APIs for customers (/api/localride), drivers (/api/driver/localride) and admins (/api/admin/localride). */
@RestController
public class LocalRideController {

    private final LocalRideService service;
    private final LocalRideRepository rides;
    private final RideOfferRepository offers;
    private final RideLocationPointRepository points;
    private final FareConfigRepository fares;
    private final AdminScope scope;
    private final AuditService audit;
    private final RideChatService chat;

    public LocalRideController(LocalRideService service, LocalRideRepository rides, RideOfferRepository offers,
                               RideLocationPointRepository points, FareConfigRepository fares, AdminScope scope, AuditService audit,
                               RideChatService chat) {
        this.chat = chat;
        this.service = service;
        this.rides = rides;
        this.offers = offers;
        this.points = points;
        this.fares = fares;
        this.scope = scope;
        this.audit = audit;
    }

    public record EstimateRequest(@NotNull Double pickupLat, @NotNull Double pickupLng, @NotNull Double dropLat, @NotNull Double dropLng) {}
    public record BookRequest(@NotBlank String vehicleType, @NotNull Double pickupLat, @NotNull Double pickupLng, @Size(max = 250) String pickupAddress,
                              @NotNull Double dropLat, @NotNull Double dropLng, @Size(max = 250) String dropAddress, String paymentMethod) {}
    public record ReasonRequest(String reason) {}
    public record PayRequest(@NotBlank String method) {}
    public record OtpRequest(@NotBlank String otp) {}
    public record ChatRequest(@NotBlank @Size(max = 500) String text) {}
    public record FareRequest(@NotNull Long cityId, @NotBlank String vehicleType, @NotNull @DecimalMin("0") BigDecimal baseFare,
                              @NotNull @DecimalMin("0") BigDecimal perKm, @NotNull @DecimalMin("0") BigDecimal perMinute,
                              @NotNull @DecimalMin("0") BigDecimal minimumFare, @DecimalMin("0") BigDecimal bookingFee,
                              @DecimalMin("1") @DecimalMax("5") BigDecimal peakMultiplier, String peakHours,
                              @DecimalMin("1") @DecimalMax("5") BigDecimal nightMultiplier, LocalTime nightStart, LocalTime nightEnd,
                              @DecimalMin("0") BigDecimal waitingPerMinute, @Min(0) Integer freeWaitingMinutes,
                              @DecimalMin("0") @DecimalMax("100") BigDecimal discountPercent, @DecimalMin("0") BigDecimal customerCancelFee,
                              @Min(0) Integer freeCancelSeconds, @DecimalMin("0") BigDecimal driverCancelPenalty, Boolean active,
                              LocalTime serviceStart, LocalTime serviceEnd, Boolean allDay,
                              @NotBlank String reason) {}

    // ---------------- customer ----------------

    @PostMapping("/api/localride/estimate")
    public LocalRideService.EstimateResult estimate(@Valid @RequestBody EstimateRequest r) {
        return service.estimate(CurrentUser.id(), r.pickupLat(), r.pickupLng(), r.dropLat(), r.dropLng());
    }

    @PostMapping("/api/localride/rides")
    public LocalRideService.RideView book(@Valid @RequestBody BookRequest r) {
        LocalRide ride = service.request(CurrentUser.id(), new LocalRideService.RideRequest(r.vehicleType(), r.pickupLat(), r.pickupLng(),
                r.pickupAddress(), r.dropLat(), r.dropLng(), r.dropAddress(), r.paymentMethod()));
        return service.customerView(CurrentUser.id(), ride.getId());
    }

    @GetMapping("/api/localride/rides")
    public Page<LocalRide> myRides(@RequestParam(defaultValue = "0") int page) {
        return rides.findByCustomerUserIdOrderByRequestedAtDesc(CurrentUser.id(), PageRequest.of(page, 30));
    }

    /** Also used for live tracking (poll every few seconds). */
    @GetMapping("/api/localride/rides/{id}")
    public LocalRideService.RideView ride(@PathVariable Long id) { return service.customerView(CurrentUser.id(), id); }

    @PostMapping("/api/localride/rides/{id}/cancel")
    public LocalRide cancel(@PathVariable Long id, @RequestBody(required = false) ReasonRequest r) {
        return service.customerCancel(CurrentUser.id(), id, r == null ? null : r.reason());
    }

    @PostMapping("/api/localride/rides/{id}/pay")
    public Payment pay(@PathVariable Long id, @Valid @RequestBody PayRequest r, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return service.payOnline(CurrentUser.id(), id, r.method(), key);
    }

    // ---------------- in-ride chat (customer and driver of the ride) ----------------

    @GetMapping({"/api/localride/rides/{id}/messages", "/api/driver/localride/rides/{id}/messages"})
    public Map<String, Object> messages(@PathVariable Long id, @RequestParam(required = false) Long after) {
        return chat.list(CurrentUser.id(), id, after);
    }

    @PostMapping({"/api/localride/rides/{id}/messages", "/api/driver/localride/rides/{id}/messages"})
    public Map<String, Object> sendMessage(@PathVariable Long id, @Valid @RequestBody ChatRequest r) {
        return chat.send(CurrentUser.id(), id, r.text());
    }

    // ---------------- driver ----------------

    @GetMapping("/api/driver/localride/offer")
    public Map<String, Object> offer() { return service.currentOffer(CurrentUser.id()).orElse(Map.of()); }

    @PostMapping("/api/driver/localride/offers/{offerId}/accept")
    public LocalRideService.RideView accept(@PathVariable Long offerId) {
        LocalRide r = service.acceptOffer(CurrentUser.id(), offerId);
        return service.driverView(CurrentUser.id(), r.getId());
    }

    @PostMapping("/api/driver/localride/offers/{offerId}/reject")
    public Map<String, Boolean> reject(@PathVariable Long offerId) {
        service.rejectOffer(CurrentUser.id(), offerId);
        return Map.of("ok", true);
    }

    @GetMapping("/api/driver/localride/current")
    public Object current() {
        Long me = CurrentUser.id();
        return rides.findByDriverUserIdAndStatusIn(me, List.of(LocalRide.ACCEPTED, LocalRide.ARRIVED, LocalRide.STARTED)).stream()
                .findFirst().map(r -> (Object) service.driverView(me, r.getId())).orElse(Map.of());
    }

    @GetMapping("/api/driver/localride/rides")
    public Page<LocalRide> driverRides(@RequestParam(defaultValue = "0") int page) {
        return rides.findByDriverUserIdOrderByRequestedAtDesc(CurrentUser.id(), PageRequest.of(page, 30));
    }

    @PostMapping("/api/driver/localride/rides/{id}/arrived")
    public LocalRide arrived(@PathVariable Long id) { return service.arrived(CurrentUser.id(), id); }

    @PostMapping("/api/driver/localride/rides/{id}/start")
    public LocalRide start(@PathVariable Long id, @Valid @RequestBody OtpRequest r) { return service.start(CurrentUser.id(), id, r.otp()); }

    @PostMapping("/api/driver/localride/rides/{id}/complete")
    public LocalRide complete(@PathVariable Long id) { return service.complete(CurrentUser.id(), id); }

    @PostMapping("/api/driver/localride/rides/{id}/cash-collected")
    public LocalRide cash(@PathVariable Long id) { return service.cashCollected(CurrentUser.id(), id); }

    @PostMapping("/api/driver/localride/rides/{id}/cancel")
    public LocalRide driverCancel(@PathVariable Long id, @RequestBody ReasonRequest r) {
        return service.driverCancel(CurrentUser.id(), id, r == null ? null : r.reason());
    }

    // ---------------- admin ----------------

    @GetMapping("/api/admin/localride/fares")
    public List<FareConfig> adminFares() {
        var filter = scope.allowedCityIds();
        return fares.findAllByOrderByCityIdAscVehicleTypeAsc().stream().filter(f -> filter == null || filter.contains(f.getCityId())).toList();
    }

    /** Create or update the fare for one city + vehicle type. */
    @PutMapping("/api/admin/localride/fares")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN')")
    @Transactional
    public FareConfig saveFare(@Valid @RequestBody FareRequest r) {
        scope.checkCity(r.cityId());
        if (!List.of("BIKE", "AUTO", "CAB").contains(r.vehicleType())) throw ApiException.badRequest("INVALID_VEHICLE_TYPE", "Choose BIKE, AUTO or CAB");
        FareConfig f = fares.findByCityIdAndVehicleType(r.cityId(), r.vehicleType()).orElseGet(FareConfig::new);
        String old = f.getId() == null ? null : describe(f);
        f.setCityId(r.cityId());
        f.setVehicleType(r.vehicleType());
        f.setBaseFare(r.baseFare());
        f.setPerKm(r.perKm());
        f.setPerMinute(r.perMinute());
        f.setMinimumFare(r.minimumFare());
        if (r.bookingFee() != null) f.setBookingFee(r.bookingFee());
        if (r.peakMultiplier() != null) f.setPeakMultiplier(r.peakMultiplier());
        // Left out = keep the current value. An empty peakHours text removes peak hours.
        if (r.peakHours() != null) f.setPeakHours(r.peakHours().isBlank() ? null : r.peakHours().trim());
        if (r.nightMultiplier() != null) f.setNightMultiplier(r.nightMultiplier());
        if (r.nightStart() != null && r.nightEnd() != null) {
            f.setNightStart(r.nightStart());
            f.setNightEnd(r.nightEnd());
        }
        if (r.waitingPerMinute() != null) f.setWaitingPerMinute(r.waitingPerMinute());
        if (r.freeWaitingMinutes() != null) f.setFreeWaitingMinutes(r.freeWaitingMinutes());
        if (r.discountPercent() != null) f.setDiscountPercent(r.discountPercent());
        if (r.customerCancelFee() != null) f.setCustomerCancelFee(r.customerCancelFee());
        if (r.freeCancelSeconds() != null) f.setFreeCancelSeconds(r.freeCancelSeconds());
        if (r.driverCancelPenalty() != null) f.setDriverCancelPenalty(r.driverCancelPenalty());
        if (r.active() != null) f.setActive(r.active());
        // Service hours: allDay=true clears them; otherwise both times are needed to change them.
        if (Boolean.TRUE.equals(r.allDay())) {
            f.setServiceStart(null);
            f.setServiceEnd(null);
        } else if (r.serviceStart() != null && r.serviceEnd() != null) {
            if (r.serviceStart().equals(r.serviceEnd())) throw ApiException.badRequest("INVALID_SERVICE_HOURS", "Start and end must be different");
            f.setServiceStart(r.serviceStart());
            f.setServiceEnd(r.serviceEnd());
        }
        f.setUpdatedBy(CurrentUser.id());
        f.setUpdatedAt(Instant.now());
        fares.save(f);
        audit.record(CurrentUser.id(), old == null ? "FARE_CREATED" : "FARE_UPDATED", "FARE_CONFIG", f.getId(), old, describe(f), r.reason());
        return f;
    }

    @GetMapping("/api/admin/localride/rides")
    public Page<LocalRide> adminRides(@RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page) {
        List<Long> filter = scope.cityFilter();
        String st = status == null || status.isBlank() ? null : status;
        return filter == null ? rides.adminAll(st, PageRequest.of(page, 50)) : rides.adminInCities(st, filter, PageRequest.of(page, 50));
    }

    /** Admin trip monitoring: ride, offers sent to drivers and the recorded route. */
    @GetMapping("/api/admin/localride/rides/{id}")
    public Map<String, Object> adminRide(@PathVariable Long id) {
        LocalRide r = rides.findById(id).orElseThrow(() -> ApiException.notFound("Ride"));
        scope.checkCity(r.getCityId());
        return Map.of("ride", r, "offers", offers.findByRideIdOrderByOfferedAtAsc(id), "route", points.findByRideIdOrderByRecordedAtAsc(id));
    }

    @PostMapping("/api/admin/localride/rides/{id}/cancel")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN','SUPPORT_ADMIN')")
    public LocalRide adminCancel(@PathVariable Long id, @RequestBody ReasonRequest r) {
        LocalRide ride = rides.findById(id).orElseThrow(() -> ApiException.notFound("Ride"));
        scope.checkCity(ride.getCityId());
        return service.adminCancel(id, r == null ? null : r.reason(), CurrentUser.id());
    }

    private static String describe(FareConfig f) {
        return "base=" + f.getBaseFare() + " km=" + f.getPerKm() + " min=" + f.getPerMinute() + " minimum=" + f.getMinimumFare()
                + " booking=" + f.getBookingFee() + " peak=" + f.getPeakMultiplier() + "@" + f.getPeakHours() + " night=" + f.getNightMultiplier()
                + "@" + f.getNightStart() + "-" + f.getNightEnd() + " wait=" + f.getWaitingPerMinute() + "/" + f.getFreeWaitingMinutes()
                + " disc=" + f.getDiscountPercent() + " cfee=" + f.getCustomerCancelFee() + "/" + f.getFreeCancelSeconds() + "s dpen="
                + f.getDriverCancelPenalty() + " active=" + f.isActive() + " hours=" + (f.serviceHoursText() == null ? "all-day" : f.serviceHoursText());
    }
}
