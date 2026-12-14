package com.ridebokking.friendlyride;

import com.ridebokking.auth.AuthService;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.GeoUtils;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.driver.DriverProfile;
import com.ridebokking.driver.DriverRepositories.DriverProfileRepository;
import com.ridebokking.driver.DriverRepositories.VehicleRepository;
import com.ridebokking.driver.DriverService;
import com.ridebokking.driver.Vehicle;
import com.ridebokking.friendlyride.FriendlyRideRepositories.*;
import com.ridebokking.geo.City;
import com.ridebokking.geo.GeoRepositories.CityRepository;
import com.ridebokking.notification.NotificationService;
import com.ridebokking.ride.RideSafety;
import com.ridebokking.user.User;
import com.ridebokking.user.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FriendlyRide: intercity carpooling with genuine cost sharing.
 * - FREE during launch: no platform fee, no subscription. Passengers pay the driver directly.
 * - Seat price is capped (distance x friendlyride.max_price_per_km) so it stays cost-sharing, not a taxi business.
 * - Only approved drivers with an approved CAR/CAB can create trips.
 * - Seats are taken under a database row lock on the trip, so seats can never go below zero.
 */
@Service
public class FriendlyRideService {

    private static final Logger log = LoggerFactory.getLogger(FriendlyRideService.class);
    private static final List<String> OPEN_REQUEST = List.of("PENDING", "COUNTERED");
    private static final List<String> LIVE_REQUEST = List.of("PENDING", "COUNTERED", "ACCEPTED");

    private final FrTripRepository trips;
    private final FrSeatRequestRepository requests;
    private final FrNegotiationRepository history;
    private final DriverProfileRepository profiles;
    private final VehicleRepository vehicles;
    private final CityRepository cities;
    private final UserRepository users;
    private final SettingsService settings;
    private final NotificationService notifications;
    private final AuditService audit;
    private final RideSafety safety;
    private final com.ridebokking.realtime.RealtimePublisher realtime;

    public FriendlyRideService(FrTripRepository trips, FrSeatRequestRepository requests, FrNegotiationRepository history,
                               DriverProfileRepository profiles, VehicleRepository vehicles, CityRepository cities, UserRepository users,
                               SettingsService settings, NotificationService notifications, AuditService audit, RideSafety safety, com.ridebokking.realtime.RealtimePublisher realtime) {
        this.realtime = realtime;
        this.trips = trips;
        this.requests = requests;
        this.history = history;
        this.profiles = profiles;
        this.vehicles = vehicles;
        this.cities = cities;
        this.users = users;
        this.settings = settings;
        this.notifications = notifications;
        this.audit = audit;
        this.safety = safety;
    }

    public record TripRequest(Long vehicleId, Long fromCityId, Long toCityId, String fromText, String toText, Instant departureAt,
                              int seats, BigDecimal seatPrice, String notes) {}

    public record TripView(FrTrip trip, String fromCity, String toCity, String driverName, BigDecimal driverRating, int driverRatingCount,
                           Map<String, Object> vehicle, BigDecimal maxSeatPrice) {}

    // ------------------------------------------------------------------ trips (driver)

    public BigDecimal maxSeatPrice(BigDecimal distanceKm) {
        return distanceKm.multiply(settings.getDecimal("friendlyride.max_price_per_km", new BigDecimal("3.0"))).setScale(0, RoundingMode.DOWN);
    }

    public BigDecimal distanceBetween(City a, City b) {
        double straight = GeoUtils.distanceKm(a.getLatitude().doubleValue(), a.getLongitude().doubleValue(), b.getLatitude().doubleValue(), b.getLongitude().doubleValue());
        double road = GeoUtils.estimatedRoadKm(straight, settings.getDecimal("maps.road_factor", new BigDecimal("1.3")).doubleValue());
        return BigDecimal.valueOf(road).setScale(1, RoundingMode.HALF_UP);
    }

    @Transactional
    public FrTrip createTrip(Long driverId, TripRequest r) {
        DriverProfile p = profiles.findById(driverId).orElseThrow(() -> ApiException.badRequest("NOT_A_DRIVER", "Please register as a driver first"));
        if (!p.isApproved()) throw ApiException.badRequest("DRIVER_NOT_APPROVED", "Your driver account is not approved yet");
        if (p.isFriendlyrideBlocked()) throw ApiException.badRequest("DRIVER_RESTRICTED", "FriendlyRide is restricted for your account. Please contact support.");
        Vehicle v = vehicles.findById(r.vehicleId() == null ? -1 : r.vehicleId()).filter(x -> x.getOwnerUserId().equals(driverId))
                .orElseThrow(() -> ApiException.notFound("Vehicle"));
        if (!v.isApproved()) throw ApiException.badRequest("VEHICLE_NOT_APPROVED", "This vehicle is not approved yet");
        if (!Set.of("CAR", "CAB").contains(v.getVehicleType())) throw ApiException.badRequest("VEHICLE_NOT_FOR_FRIENDLYRIDE", "FriendlyRide needs a car");
        if (r.seats() < 1 || r.seats() > v.getSeats() - 1) throw ApiException.badRequest("INVALID_SEATS", "Seats must be 1 to " + (v.getSeats() - 1));
        Instant now = Instant.now();
        if (r.departureAt() == null || r.departureAt().isBefore(now.plus(Duration.ofMinutes(30)))) {
            throw ApiException.badRequest("DEPARTURE_TOO_SOON", "Departure must be at least 30 minutes from now");
        }
        if (r.departureAt().isAfter(now.plus(Duration.ofDays(60)))) throw ApiException.badRequest("DEPARTURE_TOO_FAR", "Trips can be posted up to 60 days ahead");
        if (Objects.equals(r.fromCityId(), r.toCityId())) throw ApiException.badRequest("SAME_CITY", "From and To cities must be different");
        City from = cities.findById(r.fromCityId() == null ? -1 : r.fromCityId()).orElseThrow(() -> ApiException.notFound("From city"));
        City to = cities.findById(r.toCityId() == null ? -1 : r.toCityId()).orElseThrow(() -> ApiException.notFound("To city"));
        if (!from.isActive() || !to.isActive() || !from.isFriendlyRideEnabled() || !to.isFriendlyRideEnabled()) {
            throw ApiException.badRequest("FRIENDLYRIDE_NOT_AVAILABLE", "FriendlyRide is not available for these cities");
        }
        BigDecimal km = distanceBetween(from, to);
        BigDecimal max = maxSeatPrice(km);
        if (r.seatPrice() == null || r.seatPrice().signum() <= 0) throw ApiException.badRequest("INVALID_PRICE", "Seat price must be more than zero");
        if (r.seatPrice().compareTo(max) > 0) throw ApiException.badRequest("PRICE_ABOVE_COST_SHARE", "FriendlyRide is cost sharing. Maximum seat price for this trip is Rs " + max);
        FrTrip t = new FrTrip();
        t.setDriverUserId(driverId);
        t.setVehicleId(v.getId());
        t.setFromCityId(from.getId());
        t.setToCityId(to.getId());
        t.setFromText(cut(r.fromText() == null ? from.getName() : r.fromText(), 200));
        t.setToText(cut(r.toText() == null ? to.getName() : r.toText(), 200));
        t.setDepartureAt(r.departureAt());
        t.setTotalSeats(r.seats());
        t.setAvailableSeats(r.seats());
        t.setSeatPrice(r.seatPrice().setScale(2, RoundingMode.HALF_UP));
        t.setDistanceKm(km);
        t.setStatus("OPEN");
        t.setNotes(cut(r.notes(), 500));
        return trips.save(t);
    }

    private FrTrip driverTrip(Long driverId, Long tripId) {
        return trips.lock(tripId).filter(t -> t.getDriverUserId().equals(driverId)).orElseThrow(() -> ApiException.notFound("Trip"));
    }

    @Transactional
    public FrTrip startTrip(Long driverId, Long tripId) {
        FrTrip t = driverTrip(driverId, tripId);
        if (!Set.of("OPEN", "FULL").contains(t.getStatus())) throw ApiException.conflict("INVALID_TRIP_STATE", "Trip is " + t.getStatus());
        for (FrSeatRequest r : requests.findByTripIdAndStatusIn(tripId, OPEN_REQUEST)) {
            r.setStatus("EXPIRED");
            r.setUpdatedAt(Instant.now());
            log(r, null, "SYSTEM", "EXPIRE", null);
        }
        t.setStatus("STARTED");
        t.setUpdatedAt(Instant.now());
        notifyPassengers(t, "Your FriendlyRide trip to " + t.getToText() + " has started.");
        return trips.save(t);
    }

    @Transactional
    public FrTrip completeTrip(Long driverId, Long tripId) {
        FrTrip t = driverTrip(driverId, tripId);
        if (!"STARTED".equals(t.getStatus())) throw ApiException.conflict("INVALID_TRIP_STATE", "Start the trip first");
        t.setStatus("COMPLETED");
        t.setUpdatedAt(Instant.now());
        notifyPassengers(t, "Trip to " + t.getToText() + " completed. Please rate your driver.");
        return trips.save(t);
    }

    @Transactional
    public FrTrip cancelTrip(Long driverId, Long tripId, String reason) {
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason");
        return doCancel(driverTrip(driverId, tripId), reason, driverId, false);
    }

    @Transactional
    public FrTrip adminCancel(Long tripId, String reason, Long adminId) {
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason");
        FrTrip t = trips.lock(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        return doCancel(t, reason, adminId, true);
    }

    private FrTrip doCancel(FrTrip t, String reason, Long actor, boolean admin) {
        if (!Set.of("OPEN", "FULL").contains(t.getStatus())) throw ApiException.conflict("INVALID_TRIP_STATE", "Trip is " + t.getStatus());
        notifyPassengers(t, "Sorry, the FriendlyRide trip to " + t.getToText() + " was cancelled: " + reason);
        for (FrSeatRequest r : requests.findByTripIdAndStatusIn(t.getId(), LIVE_REQUEST)) {
            r.setStatus("CANCELLED");
            r.setUpdatedAt(Instant.now());
            log(r, actor, admin ? "SYSTEM" : "DRIVER", "CANCEL", null);
        }
        String old = t.getStatus();
        t.setStatus("CANCELLED");
        t.setCancelReason(reason);
        t.setUpdatedAt(Instant.now());
        audit.record(actor, admin ? "FR_TRIP_ADMIN_CANCELLED" : "FR_TRIP_CANCELLED", "FR_TRIP", t.getId(), old, "CANCELLED", reason);
        return trips.save(t);
    }

    private void notifyPassengers(FrTrip t, String message) {
        for (FrSeatRequest r : requests.findByTripIdAndStatusIn(t.getId(), List.of("ACCEPTED"))) {
            notifications.notify(r.getPassengerUserId(), "RIDE_UPDATE", AuthService.params("message", message), "FriendlyRide", "{message}");
        }
    }

    // ------------------------------------------------------------------ search (passenger)

    public List<TripView> search(Long callerId, Long fromCityId, Long toCityId, LocalDate date, int seats) {
        if (fromCityId == null || toCityId == null || date == null) throw ApiException.badRequest("SEARCH_INCOMPLETE", "Choose from, to and date");
        Instant start = date.atStartOfDay(DriverService.IST).toInstant();
        Instant end = date.plusDays(1).atStartOfDay(DriverService.IST).toInstant();
        Instant now = Instant.now();
        if (start.isBefore(now)) start = now;
        List<TripView> out = new ArrayList<>();
        for (FrTrip t : trips.search(fromCityId, toCityId, start, end, Math.max(1, seats))) {
            if (t.getDriverUserId().equals(callerId) || safety.blocked(callerId, t.getDriverUserId())) continue;
            out.add(view(t));
        }
        return out;
    }

    public TripView view(FrTrip t) {
        User d = users.findById(t.getDriverUserId()).orElseThrow();
        DriverProfile p = profiles.findById(t.getDriverUserId()).orElse(null);
        Vehicle v = vehicles.findById(t.getVehicleId()).orElseThrow();
        String from = cities.findById(t.getFromCityId()).map(City::getName).orElse("");
        String to = cities.findById(t.getToCityId()).map(City::getName).orElse("");
        return new TripView(t, from, to, d.getFullName().split(" ")[0], p == null ? BigDecimal.ZERO : p.getRatingAvg(),
                p == null ? 0 : p.getRatingCount(),
                Map.of("type", v.getVehicleType(), "model", String.valueOf(v.getModel()), "color", String.valueOf(v.getColor()),
                        "registrationNumber", v.getRegistrationNumber()), maxSeatPrice(t.getDistanceKm()));
    }

    public TripView tripView(Long tripId) { return view(trips.findById(tripId).orElseThrow(() -> ApiException.notFound("Trip"))); }

    // ------------------------------------------------------------------ seat requests + negotiation

    @Transactional
    public FrSeatRequest requestSeats(Long passengerId, Long tripId, int seats, BigDecimal offeredPrice) {
        FrTrip t = trips.findById(tripId).orElseThrow(() -> ApiException.notFound("Trip"));
        if (t.getDriverUserId().equals(passengerId)) throw ApiException.badRequest("OWN_TRIP", "You cannot book your own trip");
        if (!"OPEN".equals(t.getStatus()) || !t.getDepartureAt().isAfter(Instant.now())) throw ApiException.conflict("TRIP_NOT_OPEN", "This trip is not taking bookings");
        if (safety.blocked(passengerId, t.getDriverUserId())) throw ApiException.notFound("Trip");
        if (seats < 1 || seats > t.getAvailableSeats()) throw ApiException.conflict("SEATS_NOT_AVAILABLE", "Only " + t.getAvailableSeats() + " seat(s) left");
        if (!requests.findByTripIdAndPassengerUserIdAndStatusIn(tripId, passengerId, LIVE_REQUEST).isEmpty()) {
            throw ApiException.conflict("REQUEST_EXISTS", "You already have a request for this trip");
        }
        BigDecimal price = offeredPrice == null ? t.getSeatPrice() : offeredPrice.setScale(2, RoundingMode.HALF_UP);
        checkPrice(t, price);
        FrSeatRequest r = new FrSeatRequest();
        r.setTripId(tripId);
        r.setPassengerUserId(passengerId);
        r.setSeats(seats);
        r.setCurrentPricePerSeat(price);
        r.setLastOfferBy("PASSENGER");
        r.setStatus("PENDING");
        r.setOfferExpiresAt(expiry(t));
        requests.save(r);
        log(r, passengerId, "PASSENGER", "OFFER", price);
        notifications.notify(t.getDriverUserId(), "RIDE_UPDATE", AuthService.params("message",
                "New seat request: " + seats + " seat(s) at Rs " + price + " per seat for your trip to " + t.getToText() + "."),
                "FriendlyRide", "{message}");
        return r;
    }

    private void checkPrice(FrTrip t, BigDecimal price) {
        if (price.signum() <= 0) throw ApiException.badRequest("INVALID_PRICE", "Price must be more than zero");
        BigDecimal max = maxSeatPrice(t.getDistanceKm());
        if (price.compareTo(max) > 0) throw ApiException.badRequest("PRICE_ABOVE_COST_SHARE", "Maximum seat price for this trip is Rs " + max);
    }

    private Instant expiry(FrTrip t) {
        Instant e = Instant.now().plus(Duration.ofMinutes(settings.getInt("friendlyride.offer_expiry_minutes", 30)));
        return e.isAfter(t.getDepartureAt()) ? t.getDepartureAt() : e;
    }

    private FrSeatRequest openRequest(Long requestId, String expectedStatus) {
        FrSeatRequest r = requests.findById(requestId).orElseThrow(() -> ApiException.notFound("Request"));
        if (!expectedStatus.equals(r.getStatus())) throw ApiException.conflict("INVALID_REQUEST_STATE", "This request is " + r.getStatus().toLowerCase());
        if (r.getOfferExpiresAt().isBefore(Instant.now())) throw ApiException.conflict("OFFER_EXPIRED", "This offer has expired");
        return r;
    }

    /** Driver accepts the passenger's current offer. */
    @Transactional
    public FrSeatRequest driverAccept(Long driverId, Long requestId) {
        FrSeatRequest r = openRequest(requestId, "PENDING");
        FrTrip t = driverTrip(driverId, r.getTripId());
        return confirm(t, r, driverId, "DRIVER");
    }

    /** Passenger accepts the driver's counter-offer. */
    @Transactional
    public FrSeatRequest passengerAccept(Long passengerId, Long requestId) {
        FrSeatRequest r = openRequest(requestId, "COUNTERED");
        if (!r.getPassengerUserId().equals(passengerId)) throw ApiException.notFound("Request");
        FrTrip t = trips.lock(r.getTripId()).orElseThrow();
        return confirm(t, r, passengerId, "PASSENGER");
    }

    /** Seats are taken here, with the trip row locked. */
    private FrSeatRequest confirm(FrTrip t, FrSeatRequest r, Long actor, String role) {
        if (!"OPEN".equals(t.getStatus()) || !t.getDepartureAt().isAfter(Instant.now())) throw ApiException.conflict("TRIP_NOT_OPEN", "This trip is not taking bookings");
        if (safety.blocked(r.getPassengerUserId(), t.getDriverUserId())) {
            throw ApiException.conflict("USER_BLOCKED", "This booking cannot be confirmed");
        }
        if (t.getAvailableSeats() < r.getSeats()) throw ApiException.conflict("SEATS_NOT_AVAILABLE", "Only " + t.getAvailableSeats() + " seat(s) left");
        t.setAvailableSeats(t.getAvailableSeats() - r.getSeats());
        if (t.getAvailableSeats() == 0) t.setStatus("FULL");
        t.setUpdatedAt(Instant.now());
        trips.save(t);
        r.setStatus("ACCEPTED");
        r.setAgreedPricePerSeat(r.getCurrentPricePerSeat());
        r.setUpdatedAt(Instant.now());
        requests.save(r);
        log(r, actor, role, "ACCEPT", r.getCurrentPricePerSeat());
        Long other = "DRIVER".equals(role) ? r.getPassengerUserId() : t.getDriverUserId();
        notifications.notify(other, "RIDE_UPDATE", AuthService.params("message",
                "Booking confirmed: " + r.getSeats() + " seat(s) at Rs " + r.getAgreedPricePerSeat() + " per seat, trip to " + t.getToText() + "."),
                "FriendlyRide", "{message}");
        return r;
    }

    @Transactional
    public FrSeatRequest driverReject(Long driverId, Long requestId) {
        FrSeatRequest r = requests.findById(requestId).orElseThrow(() -> ApiException.notFound("Request"));
        driverTrip(driverId, r.getTripId());
        if (!OPEN_REQUEST.contains(r.getStatus())) throw ApiException.conflict("INVALID_REQUEST_STATE", "This request is " + r.getStatus().toLowerCase());
        r.setStatus("REJECTED");
        r.setUpdatedAt(Instant.now());
        requests.save(r);
        log(r, driverId, "DRIVER", "REJECT", null);
        notifications.notify(r.getPassengerUserId(), "RIDE_UPDATE", AuthService.params("message", "Your seat request was not accepted by the driver."), "FriendlyRide", "{message}");
        return r;
    }

    @Transactional
    public FrSeatRequest driverCounter(Long driverId, Long requestId, BigDecimal price) {
        FrSeatRequest r = openRequest(requestId, "PENDING");
        FrTrip t = driverTrip(driverId, r.getTripId());
        return counter(t, r, driverId, "DRIVER", price);
    }

    @Transactional
    public FrSeatRequest passengerCounter(Long passengerId, Long requestId, BigDecimal price) {
        FrSeatRequest r = openRequest(requestId, "COUNTERED");
        if (!r.getPassengerUserId().equals(passengerId)) throw ApiException.notFound("Request");
        FrTrip t = trips.findById(r.getTripId()).orElseThrow();
        return counter(t, r, passengerId, "PASSENGER", price);
    }

    private FrSeatRequest counter(FrTrip t, FrSeatRequest r, Long actor, String role, BigDecimal price) {
        if (price == null) throw ApiException.badRequest("INVALID_PRICE", "Enter a price");
        BigDecimal p = price.setScale(2, RoundingMode.HALF_UP);
        checkPrice(t, p);
        int max = settings.getInt("friendlyride.max_counter_rounds", 6);
        if (r.getRounds() >= max) throw ApiException.conflict("TOO_MANY_ROUNDS", "Negotiation limit reached. Please accept or reject.");
        r.setCurrentPricePerSeat(p);
        r.setLastOfferBy(role);
        r.setRounds(r.getRounds() + 1);
        r.setStatus("DRIVER".equals(role) ? "COUNTERED" : "PENDING");
        r.setOfferExpiresAt(expiry(t));
        r.setUpdatedAt(Instant.now());
        requests.save(r);
        log(r, actor, role, "COUNTER", p);
        Long other = "DRIVER".equals(role) ? r.getPassengerUserId() : t.getDriverUserId();
        notifications.notify(other, "RIDE_UPDATE", AuthService.params("message",
                "New price offer: Rs " + p + " per seat for the trip to " + t.getToText() + "."), "FriendlyRide", "{message}");
        return r;
    }

    /** Passenger cancels. An accepted booking gives the seats back (before the trip starts). */
    @Transactional
    public FrSeatRequest passengerCancel(Long passengerId, Long requestId) {
        FrSeatRequest r = requests.findById(requestId).filter(x -> x.getPassengerUserId().equals(passengerId))
                .orElseThrow(() -> ApiException.notFound("Request"));
        if (OPEN_REQUEST.contains(r.getStatus())) {
            r.setStatus("CANCELLED");
        } else if ("ACCEPTED".equals(r.getStatus())) {
            FrTrip t = trips.lock(r.getTripId()).orElseThrow();
            if (!Set.of("OPEN", "FULL").contains(t.getStatus())) throw ApiException.conflict("TRIP_STARTED", "The trip has already started");
            t.setAvailableSeats(t.getAvailableSeats() + r.getSeats());
            if ("FULL".equals(t.getStatus())) t.setStatus("OPEN");
            t.setUpdatedAt(Instant.now());
            trips.save(t);
            r.setStatus("CANCELLED");
            notifications.notify(t.getDriverUserId(), "RIDE_UPDATE", AuthService.params("message",
                    "A passenger cancelled " + r.getSeats() + " seat(s) on your trip to " + t.getToText() + "."), "FriendlyRide", "{message}");
        } else {
            throw ApiException.conflict("INVALID_REQUEST_STATE", "This request is " + r.getStatus().toLowerCase());
        }
        r.setUpdatedAt(Instant.now());
        requests.save(r);
        log(r, passengerId, "PASSENGER", "CANCEL", null);
        return r;
    }

    public List<FrNegotiation> history(Long userId, Long requestId) {
        FrSeatRequest r = requests.findById(requestId).orElseThrow(() -> ApiException.notFound("Request"));
        FrTrip t = trips.findById(r.getTripId()).orElseThrow();
        if (!r.getPassengerUserId().equals(userId) && !t.getDriverUserId().equals(userId)) throw ApiException.notFound("Request");
        return history.findByRequestIdOrderByCreatedAtAsc(requestId);
    }

    public List<FrSeatRequest> tripRequests(Long driverId, Long tripId) {
        FrTrip t = trips.findById(tripId).filter(x -> x.getDriverUserId().equals(driverId)).orElseThrow(() -> ApiException.notFound("Trip"));
        return requests.findByTripIdOrderByCreatedAtAsc(t.getId());
    }

    /** Every minute: offers nobody answered in time expire. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 45_000)
    @Transactional
    public void scheduledExpiry() {
        expireOffers(Instant.now());
    }

    @Transactional
    public int expireOffers(Instant now) {
        int n = 0;
        for (FrSeatRequest r : requests.findByStatusInAndOfferExpiresAtBefore(OPEN_REQUEST, now)) {
            r.setStatus("EXPIRED");
            r.setUpdatedAt(now);
            requests.save(r);
            log(r, null, "SYSTEM", "EXPIRE", null);
            notifications.notify(r.getPassengerUserId(), "RIDE_UPDATE", AuthService.params("message", "Your FriendlyRide price offer expired."), "FriendlyRide", "{message}");
            n++;
        }
        if (n > 0) log.info("Expired {} FriendlyRide offers", n);
        return n;
    }

    private void log(FrSeatRequest r, Long by, String role, String action, BigDecimal price) {
        FrNegotiation n = new FrNegotiation();
        n.setRequestId(r.getId());
        n.setByUserId(by);
        n.setByRole(role);
        n.setAction(action);
        n.setPricePerSeat(price);
        history.save(n);
        // Live negotiation update to both sides (/user/queue/friendlyride); apps reload details via REST.
        Map<String, Object> event = new java.util.LinkedHashMap<>();
        event.put("type", "FR_REQUEST");
        event.put("requestId", r.getId());
        event.put("tripId", r.getTripId());
        event.put("action", action);
        event.put("status", r.getStatus());
        realtime.publishToUser(r.getPassengerUserId(), "friendlyride", event);
        trips.findById(r.getTripId()).ifPresent(t -> realtime.publishToUser(t.getDriverUserId(), "friendlyride", event));
    }

    private static String cut(String s, int max) { return s == null ? null : (s.length() > max ? s.substring(0, max) : s); }
}
