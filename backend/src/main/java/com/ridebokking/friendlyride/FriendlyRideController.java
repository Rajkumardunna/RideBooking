package com.ridebokking.friendlyride;

import com.ridebokking.common.ApiException;
import com.ridebokking.geo.AdminScope;
import com.ridebokking.friendlyride.FriendlyRideRepositories.*;
import com.ridebokking.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** FriendlyRide APIs: passengers (/api/friendlyride), drivers (/api/driver/friendlyride), admins (/api/admin/friendlyride). */
@RestController
public class FriendlyRideController {

    private final FriendlyRideService service;
    private final FrTripRepository trips;
    private final FrSeatRequestRepository requests;
    private final AdminScope scope;

    public FriendlyRideController(FriendlyRideService service, FrTripRepository trips, FrSeatRequestRepository requests, AdminScope scope) {
        this.service = service;
        this.trips = trips;
        this.requests = requests;
        this.scope = scope;
    }

    public record CreateTrip(@NotNull Long vehicleId, @NotNull Long fromCityId, @NotNull Long toCityId, @Size(max = 200) String fromText,
                             @Size(max = 200) String toText, @NotNull Instant departureAt, @Min(1) @Max(7) int seats,
                             @NotNull BigDecimal seatPrice, @Size(max = 500) String notes) {}
    public record SeatRequest(@Min(1) @Max(7) int seats, BigDecimal pricePerSeat) {}
    public record PriceRequest(@NotNull BigDecimal pricePerSeat) {}
    public record ReasonRequest(String reason) {}

    // ---------------- passenger ----------------

    @GetMapping("/api/friendlyride/search")
    public List<FriendlyRideService.TripView> search(@RequestParam Long fromCityId, @RequestParam Long toCityId,
                                                     @RequestParam LocalDate date, @RequestParam(defaultValue = "1") int seats) {
        return service.search(CurrentUser.id(), fromCityId, toCityId, date, seats);
    }

    @GetMapping("/api/friendlyride/trips/{id}")
    public FriendlyRideService.TripView trip(@PathVariable Long id) { return service.tripView(id); }

    @PostMapping("/api/friendlyride/trips/{id}/requests")
    public FrSeatRequest request(@PathVariable Long id, @Valid @RequestBody SeatRequest r) {
        return service.requestSeats(CurrentUser.id(), id, r.seats(), r.pricePerSeat());
    }

    @GetMapping("/api/friendlyride/requests")
    public List<FrSeatRequest> myRequests() { return requests.findByPassengerUserIdOrderByCreatedAtDesc(CurrentUser.id()); }

    @PostMapping("/api/friendlyride/requests/{id}/accept")
    public FrSeatRequest accept(@PathVariable Long id) { return service.passengerAccept(CurrentUser.id(), id); }

    @PostMapping("/api/friendlyride/requests/{id}/counter")
    public FrSeatRequest counter(@PathVariable Long id, @Valid @RequestBody PriceRequest r) {
        return service.passengerCounter(CurrentUser.id(), id, r.pricePerSeat());
    }

    @PostMapping("/api/friendlyride/requests/{id}/cancel")
    public FrSeatRequest cancel(@PathVariable Long id) { return service.passengerCancel(CurrentUser.id(), id); }

    /** Negotiation history; works for the passenger and the driver of the trip. */
    @GetMapping("/api/friendlyride/requests/{id}/history")
    public List<FrNegotiation> history(@PathVariable Long id) { return service.history(CurrentUser.id(), id); }

    // ---------------- driver ----------------

    @PostMapping("/api/driver/friendlyride/trips")
    public FrTrip create(@Valid @RequestBody CreateTrip r) {
        return service.createTrip(CurrentUser.id(), new FriendlyRideService.TripRequest(r.vehicleId(), r.fromCityId(), r.toCityId(),
                r.fromText(), r.toText(), r.departureAt(), r.seats(), r.seatPrice(), r.notes()));
    }

    @GetMapping("/api/driver/friendlyride/trips")
    public List<FrTrip> myTrips() { return trips.findByDriverUserIdOrderByDepartureAtDesc(CurrentUser.id()); }

    @GetMapping("/api/driver/friendlyride/trips/{id}/requests")
    public List<FrSeatRequest> tripRequests(@PathVariable Long id) { return service.tripRequests(CurrentUser.id(), id); }

    @PostMapping("/api/driver/friendlyride/requests/{id}/accept")
    public FrSeatRequest driverAccept(@PathVariable Long id) { return service.driverAccept(CurrentUser.id(), id); }

    @PostMapping("/api/driver/friendlyride/requests/{id}/reject")
    public FrSeatRequest driverReject(@PathVariable Long id) { return service.driverReject(CurrentUser.id(), id); }

    @PostMapping("/api/driver/friendlyride/requests/{id}/counter")
    public FrSeatRequest driverCounter(@PathVariable Long id, @Valid @RequestBody PriceRequest r) {
        return service.driverCounter(CurrentUser.id(), id, r.pricePerSeat());
    }

    @PostMapping("/api/driver/friendlyride/trips/{id}/start")
    public FrTrip start(@PathVariable Long id) { return service.startTrip(CurrentUser.id(), id); }

    @PostMapping("/api/driver/friendlyride/trips/{id}/complete")
    public FrTrip complete(@PathVariable Long id) { return service.completeTrip(CurrentUser.id(), id); }

    @PostMapping("/api/driver/friendlyride/trips/{id}/cancel")
    public FrTrip cancelTrip(@PathVariable Long id, @RequestBody ReasonRequest r) {
        return service.cancelTrip(CurrentUser.id(), id, r == null ? null : r.reason());
    }

    // ---------------- admin ----------------

    @GetMapping("/api/admin/friendlyride/trips")
    public Page<FrTrip> adminTrips(@RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page) {
        List<Long> filter = scope.cityFilter();
        String st = status == null || status.isBlank() ? null : status;
        return filter == null ? trips.adminAll(st, PageRequest.of(page, 50)) : trips.adminInCities(st, filter, PageRequest.of(page, 50));
    }

    @GetMapping("/api/admin/friendlyride/trips/{id}")
    public Map<String, Object> adminTrip(@PathVariable Long id) {
        FrTrip t = trips.findById(id).orElseThrow(() -> ApiException.notFound("Trip"));
        checkScope(t);
        return Map.of("trip", t, "requests", requests.findByTripIdOrderByCreatedAtAsc(id));
    }

    @PostMapping("/api/admin/friendlyride/trips/{id}/cancel")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','CITY_ADMIN','SUPPORT_ADMIN')")
    public FrTrip adminCancel(@PathVariable Long id, @RequestBody ReasonRequest r) {
        checkScope(trips.findById(id).orElseThrow(() -> ApiException.notFound("Trip")));
        return service.adminCancel(id, r == null ? null : r.reason(), CurrentUser.id());
    }

    private void checkScope(FrTrip t) {
        List<Long> filter = scope.cityFilter();
        if (filter != null && !filter.contains(t.getFromCityId()) && !filter.contains(t.getToCityId())) throw ApiException.notFound("Trip");
    }
}
