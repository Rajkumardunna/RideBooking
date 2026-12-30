package com.ridebokking.localride;

import com.ridebokking.auth.AuthService;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.GeoUtils;
import com.ridebokking.common.Refs;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.driver.DriverLocationListener;
import com.ridebokking.driver.DriverProfile;
import com.ridebokking.driver.DriverRepositories.DriverProfileRepository;
import com.ridebokking.driver.DriverRepositories.VehicleRepository;
import com.ridebokking.driver.DriverService;
import com.ridebokking.driver.EarningsService;
import com.ridebokking.driver.Vehicle;
import com.ridebokking.geo.City;
import com.ridebokking.geo.GeoRepositories.CityRepository;
import com.ridebokking.geo.GeoRepositories.ServiceAreaRepository;
import com.ridebokking.geo.ServiceArea;
import com.ridebokking.localride.FareCalculator.FareBreakdown;
import com.ridebokking.localride.LocalRideRepositories.*;
import com.ridebokking.notification.NotificationService;
import com.ridebokking.payment.Payment;
import com.ridebokking.payment.PaymentHandler;
import com.ridebokking.payment.PaymentService;
import com.ridebokking.user.User;
import com.ridebokking.user.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * LocalRide: bike, auto and cab rides inside one city.
 * Flow: estimate → request (SEARCHING) → driver accepts (ACCEPTED) → ARRIVED → start with ride OTP
 * (STARTED) → COMPLETED with final fare → paid by cash (driver confirms) or online.
 */
@Service
public class LocalRideService implements PaymentHandler, DriverLocationListener {

    public static final String PURPOSE = "LOCAL_RIDE";
    private static final Set<String> STARTED_OR_LATER = Set.of(LocalRide.STARTED, LocalRide.COMPLETED);

    private final LocalRideRepository rides;
    private final RideOfferRepository offers;
    private final RideLocationPointRepository points;
    private final FareConfigRepository fares;
    private final ServiceAreaRepository areas;
    private final CityRepository cities;
    private final DriverProfileRepository profiles;
    private final VehicleRepository vehicles;
    private final DriverService drivers;
    private final UserRepository users;
    private final MatchingService matching;
    private final PaymentService payments;
    private final EarningsService earnings;
    private final SettingsService settings;
    private final RideRingtones ringtones;
    private final NotificationService notifications;
    private final AuditService audit;
    private final com.ridebokking.realtime.RealtimePublisher realtime;

    public LocalRideService(LocalRideRepository rides, RideOfferRepository offers, RideLocationPointRepository points,
                            FareConfigRepository fares, ServiceAreaRepository areas, CityRepository cities,
                            DriverProfileRepository profiles, VehicleRepository vehicles, DriverService drivers, UserRepository users,
                            MatchingService matching, PaymentService payments, EarningsService earnings, SettingsService settings, RideRingtones ringtones,
                            NotificationService notifications, AuditService audit, com.ridebokking.realtime.RealtimePublisher realtime) {
        this.realtime = realtime;
        this.rides = rides;
        this.offers = offers;
        this.points = points;
        this.fares = fares;
        this.areas = areas;
        this.cities = cities;
        this.profiles = profiles;
        this.vehicles = vehicles;
        this.drivers = drivers;
        this.users = users;
        this.matching = matching;
        this.payments = payments;
        this.earnings = earnings;
        this.settings = settings;
        this.ringtones = ringtones;
        this.notifications = notifications;
        this.audit = audit;
    }

    // ------------------------------------------------------------------ first ride free

    @org.springframework.beans.factory.annotation.Autowired
    private com.ridebokking.launch.LaunchOffers texts;

    /** Admin > Launch offer: the first ride of each customer is free. The driver bears it; RideBooking pays nothing. */
    private boolean firstRideFree(Long customerId) {
        return customerId != null && settings.getBool("localride.first_ride_free.enabled", false)
                && !rides.existsByCustomerUserIdAndStatus(customerId, LocalRide.COMPLETED);
    }

    private BigDecimal firstRideCap() { return settings.getDecimal("localride.first_ride_free.max_amount", BigDecimal.ZERO); }

    /** What the customer or the driver reads about a free first ride, per language; null on every other ride. */
    private Map<String, String> firstRideText(LocalRide r, boolean forCustomer) {
        if (!r.isFirstRideFree()) return null;
        if (forCustomer) return texts.texts("localride.first_ride_free.text", Map.of());
        BigDecimal fare = r.getFinalFare() != null ? r.getFinalFare() : r.getEstFare();
        return texts.texts("localride.first_ride_free.driver_text",
                Map.of("earn", com.ridebokking.launch.LaunchOffers.rupees(fare.subtract(r.getPreviousDues()))));
    }

    // ------------------------------------------------------------------ estimate

    public record Estimate(String vehicleType, FareBreakdown fare, Integer pickupEtaMinutes, int availableDrivers,
                           boolean open, String serviceHours, Rates rates) {}

    /** The Admin-configured rates behind a fare, shown to customers so they can see how the price is made. */
    public record Rates(java.math.BigDecimal baseFare, java.math.BigDecimal perKm, java.math.BigDecimal perMinute,
                        java.math.BigDecimal minimumFare, java.math.BigDecimal bookingFee) {
        static Rates of(FareConfig f) { return new Rates(f.getBaseFare(), f.getPerKm(), f.getPerMinute(), f.getMinimumFare(), f.getBookingFee()); }
    }
    public record EstimateResult(Long cityId, String cityName, double distanceKm, int tripMinutes, List<Estimate> options,
                                 Map<String, String> firstRideText) {}

    /** Both points must be inside an active service area of the same city, and LocalRide must be on for that city. */
    public City locate(double pLat, double pLng, double dLat, double dLng) {
        Long pickupCity = null;
        for (ServiceArea a : areas.findByActiveTrue()) {
            if (a.contains(pLat, pLng)) { pickupCity = a.getCityId(); break; }
        }
        if (pickupCity == null) throw ApiException.badRequest("PICKUP_OUTSIDE_SERVICE_AREA", "Sorry, LocalRide is not available at this pickup point");
        final Long cityId = pickupCity;
        boolean dropOk = areas.findByCityIdAndActiveTrue(cityId).stream().anyMatch(a -> a.contains(dLat, dLng));
        if (!dropOk) throw ApiException.badRequest("DROP_OUTSIDE_SERVICE_AREA", "Drop point is outside the city service area. LocalRide is for trips inside the city only.");
        City c = cities.findById(cityId).orElseThrow();
        if (!c.isActive() || !c.isLocalRideEnabled()) throw ApiException.badRequest("LOCALRIDE_NOT_AVAILABLE", "LocalRide is not available in " + c.getName() + " yet");
        return c;
    }

    public EstimateResult estimate(Long customerId, double pLat, double pLng, double dLat, double dLng) {
        City c = locate(pLat, pLng, dLat, dLng);
        double km = round2(matching.roadKm(GeoUtils.distanceKm(pLat, pLng, dLat, dLng)));
        int minutes = matching.etaMinutes(km);
        BigDecimal dues = unpaidFees(customerId);
        LocalTime now = LocalTime.now(DriverService.IST);
        boolean free = firstRideFree(customerId);
        BigDecimal cap = firstRideCap();
        List<Estimate> out = new ArrayList<>();
        for (FareConfig f : fares.findByCityIdAndActiveTrueOrderByVehicleTypeAsc(c.getId())) {
            boolean open = f.isOpenAt(now);
            var cands = open ? matching.candidates(f.getVehicleType(), pLat, pLng, null, customerId, Instant.now()) : List.<MatchingService.Candidate>of();
            Integer eta = cands.isEmpty() ? null : matching.etaMinutes(matching.roadKm(cands.get(0).distanceKm()));
            FareBreakdown fb = FareCalculator.calculate(f, km, minutes, 0, now, dues);
            out.add(new Estimate(f.getVehicleType(), free ? fb.firstRideFree(cap) : fb, eta, cands.size(),
                    open, f.serviceHoursText(), Rates.of(f)));
        }
        if (out.isEmpty()) throw ApiException.badRequest("LOCALRIDE_NOT_AVAILABLE", "No vehicle types are set up for " + c.getName());
        return new EstimateResult(c.getId(), c.getName(), km, minutes, out, free ? texts.texts("localride.first_ride_free.text", Map.of()) : null);
    }

    private BigDecimal unpaidFees(Long customerId) {
        if (customerId == null) return BigDecimal.ZERO;
        return rides.findByCustomerUserIdAndCancellationFeeGreaterThanAndFeeSettledFalse(customerId, BigDecimal.ZERO).stream()
                .map(LocalRide::getCancellationFee).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // ------------------------------------------------------------------ customer

    public record RideRequest(String vehicleType, double pickupLat, double pickupLng, String pickupAddress,
                              double dropLat, double dropLng, String dropAddress, String paymentMethod) {}

    @Transactional
    public LocalRide request(Long customerId, RideRequest r) {
        if (!Vehicle.LOCAL_TYPES.contains(r.vehicleType())) throw ApiException.badRequest("INVALID_VEHICLE_TYPE", "Choose BIKE, AUTO or CAB");
        String method = r.paymentMethod() == null ? "CASH" : r.paymentMethod();
        if (!payments.enabledMethods().contains(method)) throw ApiException.badRequest("PAYMENT_METHOD_DISABLED", "This payment method is not available");
        if (!rides.findByCustomerUserIdAndStatusIn(customerId, LocalRide.ACTIVE).isEmpty()) {
            throw ApiException.conflict("RIDE_ALREADY_ACTIVE", "You already have an active ride");
        }
        if (GeoUtils.distanceKm(r.pickupLat(), r.pickupLng(), r.dropLat(), r.dropLng()) < 0.2) {
            throw ApiException.badRequest("TRIP_TOO_SHORT", "Pickup and drop are too close");
        }
        City c = locate(r.pickupLat(), r.pickupLng(), r.dropLat(), r.dropLng());
        FareConfig f = fares.findByCityIdAndVehicleType(c.getId(), r.vehicleType()).filter(FareConfig::isActive)
                .orElseThrow(() -> ApiException.badRequest("VEHICLE_TYPE_NOT_AVAILABLE", r.vehicleType() + " is not available in " + c.getName()));
        if (!f.isOpenAt(LocalTime.now(DriverService.IST))) {
            throw ApiException.badRequest("OUTSIDE_SERVICE_HOURS", r.vehicleType() + " rides in " + c.getName() + " run " + f.serviceHoursText().replace("-", " to "));
        }
        double km = round2(matching.roadKm(GeoUtils.distanceKm(r.pickupLat(), r.pickupLng(), r.dropLat(), r.dropLng())));
        int minutes = matching.etaMinutes(km);
        FareBreakdown fb = FareCalculator.calculate(f, km, minutes, 0, LocalTime.now(DriverService.IST), unpaidFees(customerId));
        LocalRide ride = new LocalRide();
        if (firstRideFree(customerId)) {
            ride.setFirstRideFree(true);
            ride.setFirstRideCap(firstRideCap());
            fb = fb.firstRideFree(ride.getFirstRideCap());
            ride.setFirstRideDiscount(fb.firstRideDiscount());
            ride.setPreviousDues(fb.previousDues());
        }
        ride.setRideRef(Refs.next("LR", 8));
        ride.setCustomerUserId(customerId);
        ride.setVehicleType(r.vehicleType());
        ride.setCityId(c.getId());
        ride.setPickupLat(r.pickupLat());
        ride.setPickupLng(r.pickupLng());
        ride.setPickupAddress(cut(r.pickupAddress(), 250));
        ride.setDropLat(r.dropLat());
        ride.setDropLng(r.dropLng());
        ride.setDropAddress(cut(r.dropAddress(), 250));
        ride.setEstDistanceKm(BigDecimal.valueOf(km).setScale(2, RoundingMode.HALF_UP));
        ride.setEstMinutes(minutes);
        ride.setEstFare(fb.total());
        ride.setFareBreakdown(fb.toJson());
        ride.setPaymentMethod(method);
        ride.setStatus(LocalRide.SEARCHING);
        rides.save(ride);
        live(ride);
        matching.dispatch(ride, Instant.now());
        return ride;
    }

    /** person = the driver (for the customer) or the customer (for the driver). */
    public record RideView(LocalRide ride, String rideOtp, Map<String, Object> person, Map<String, Object> vehicle, Integer etaMinutes,
                           Map<String, String> firstRideText) {}

    public RideView customerView(Long customerId, Long rideId) {
        LocalRide r = rides.findById(rideId).filter(x -> x.getCustomerUserId().equals(customerId)).orElseThrow(() -> ApiException.notFound("Ride"));
        return view(r, true);
    }

    public RideView driverView(Long driverId, Long rideId) {
        LocalRide r = rides.findById(rideId).filter(x -> driverId.equals(x.getDriverUserId())).orElseThrow(() -> ApiException.notFound("Ride"));
        return view(r, false);
    }

    private RideView view(LocalRide r, boolean forCustomer) {
        Map<String, Object> person = null;
        Map<String, Object> vehicle = null;
        Integer eta = null;
        if (r.getDriverUserId() != null) {
            DriverProfile p = profiles.findById(r.getDriverUserId()).orElse(null);
            person = new LinkedHashMap<>();
            if (forCustomer) {
                User d = users.findById(r.getDriverUserId()).orElse(null);
                if (d != null) person.put("name", d.getFullName());
                person.put("userId", r.getDriverUserId()); // for Report / Block
                if (p != null) person.put("rating", p.getRatingAvg());
            } else {
                User c = users.findById(r.getCustomerUserId()).orElse(null);
                if (c != null) person.put("name", c.getFullName());
                person.put("userId", r.getCustomerUserId()); // for Report / Block
            }
            boolean live = Set.of(LocalRide.ACCEPTED, LocalRide.ARRIVED, LocalRide.STARTED).contains(r.getStatus());
            // Phone of the other person, only while the ride is live, so the driver and customer can call each other.
            if (live) {
                Map<String, Object> who = person;
                users.findById(forCustomer ? r.getDriverUserId() : r.getCustomerUserId())
                        .map(User::getPhone).filter(ph -> ph != null && !ph.isBlank())
                        .ifPresent(ph -> who.put("phone", ph));
            }
            if (p != null && live && p.getCurrentLat() != null) {
                person.put("driverLat", p.getCurrentLat());
                person.put("driverLng", p.getCurrentLng());
                person.put("locationUpdatedAt", p.getLocationUpdatedAt());
                double tLat = LocalRide.STARTED.equals(r.getStatus()) ? r.getDropLat() : r.getPickupLat();
                double tLng = LocalRide.STARTED.equals(r.getStatus()) ? r.getDropLng() : r.getPickupLng();
                eta = matching.etaMinutes(matching.roadKm(GeoUtils.distanceKm(p.getCurrentLat(), p.getCurrentLng(), tLat, tLng)));
            }
        }
        if (r.getVehicleId() != null) {
            Vehicle v = vehicles.findById(r.getVehicleId()).orElse(null);
            if (v != null) vehicle = Map.of("type", v.getVehicleType(), "registrationNumber", v.getRegistrationNumber(),
                    "model", String.valueOf(v.getModel()), "color", String.valueOf(v.getColor()));
        }
        boolean showOtp = forCustomer && Set.of(LocalRide.ACCEPTED, LocalRide.ARRIVED).contains(r.getStatus());
        return new RideView(r, showOtp ? r.getRideOtp() : null, person, vehicle, eta, firstRideText(r, forCustomer));
    }

    /** Customer cancellation policy (Admin-set per city and vehicle type). */
    @Transactional
    public LocalRide customerCancel(Long customerId, Long rideId, String reason) {
        LocalRide r = rides.lock(rideId).filter(x -> x.getCustomerUserId().equals(customerId)).orElseThrow(() -> ApiException.notFound("Ride"));
        if (STARTED_OR_LATER.contains(r.getStatus())) throw ApiException.conflict("RIDE_ALREADY_STARTED", "The ride has started and cannot be cancelled. Ask the driver to end the trip.");
        if (!LocalRide.ACTIVE.contains(r.getStatus())) throw ApiException.conflict("RIDE_NOT_ACTIVE", "This ride is already " + r.getStatus().toLowerCase());
        BigDecimal fee = BigDecimal.ZERO;
        if (r.getDriverUserId() != null && r.getAcceptedAt() != null) {
            FareConfig f = fares.findByCityIdAndVehicleType(r.getCityId(), r.getVehicleType()).orElse(null);
            if (f != null && Duration.between(r.getAcceptedAt(), Instant.now()).getSeconds() > f.getFreeCancelSeconds()) {
                fee = f.getCustomerCancelFee();
            }
        }
        cancelOpenOffers(r.getId());
        r.setStatus(LocalRide.CANCELLED_BY_CUSTOMER);
        r.setCancelledAt(Instant.now());
        r.setCancelledBy("CUSTOMER");
        r.setCancelReason(cut(reason, 300));
        r.setCancellationFee(fee);
        r.setFeeDriverUserId(fee.signum() > 0 ? r.getDriverUserId() : null);
        r.setFeeSettled(fee.signum() == 0);
        rides.save(r);
        live(r);
        if (r.getDriverUserId() != null) {
            notifications.notify(r.getDriverUserId(), "RIDE_UPDATE", AuthService.params("message", "The customer cancelled ride " + r.getRideRef() + "."), "Ride", "{message}");
        }
        return r;
    }

    @Transactional
    public Payment payOnline(Long customerId, Long rideId, String method, String idempotencyKey) {
        LocalRide r = rides.lock(rideId).filter(x -> x.getCustomerUserId().equals(customerId)).orElseThrow(() -> ApiException.notFound("Ride"));
        if (!LocalRide.COMPLETED.equals(r.getStatus())) throw ApiException.conflict("RIDE_NOT_COMPLETED", "You can pay after the ride is completed");
        if ("PAID".equals(r.getPaymentStatus())) throw ApiException.conflict("ALREADY_PAID", "This ride is already paid");
        if ("CASH".equals(method)) throw ApiException.badRequest("USE_CASH_WITH_DRIVER", "For cash, please pay the driver");
        return payments.create(customerId, PURPOSE, r.getId(), r.getFinalFare(), method, idempotencyKey);
    }

    // ------------------------------------------------------------------ driver

    public Optional<Map<String, Object>> currentOffer(Long driverId) {
        return offers.findByDriverUserIdAndStatus(driverId, "OFFERED").stream().findFirst().map(o -> {
            LocalRide r = rides.findById(o.getRideId()).orElseThrow();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("offerId", o.getId());
            m.put("expiresAt", o.getExpiresAt());
            // Seconds, not only a time: a driver phone with a wrong clock must still ring and count down correctly.
            m.put("secondsLeft", Math.max(0, java.time.Duration.between(Instant.now(), o.getExpiresAt()).toSeconds()));
            m.put("timeoutSeconds", java.time.Duration.between(o.getOfferedAt(), o.getExpiresAt()).toSeconds());
            m.put("ring", ringtones.current());
            m.put("distanceToPickupKm", o.getDistanceKm());
            m.put("rideId", r.getId());
            m.put("vehicleType", r.getVehicleType());
            m.put("pickup", Map.of("lat", r.getPickupLat(), "lng", r.getPickupLng(), "address", String.valueOf(r.getPickupAddress())));
            m.put("drop", Map.of("lat", r.getDropLat(), "lng", r.getDropLng(), "address", String.valueOf(r.getDropAddress())));
            m.put("estFare", r.getEstFare());
            if (r.isFirstRideFree()) m.put("firstRideText", firstRideText(r, false));
            m.put("estDistanceKm", r.getEstDistanceKm());
            m.put("paymentMethod", r.getPaymentMethod());
            return m;
        });
    }

    @Transactional
    public LocalRide acceptOffer(Long driverId, Long offerId) {
        RideOffer o = offers.findById(offerId).filter(x -> x.getDriverUserId().equals(driverId)).orElseThrow(() -> ApiException.notFound("Ride request"));
        LocalRide r = rides.lock(o.getRideId()).orElseThrow();
        o = offers.findById(offerId).orElseThrow();
        if (!"OFFERED".equals(o.getStatus()) || o.getExpiresAt().isBefore(Instant.now()) || !LocalRide.SEARCHING.equals(r.getStatus())) {
            throw ApiException.conflict("OFFER_EXPIRED", "This ride request is no longer available");
        }
        DriverProfile p = drivers.profileOrThrow(driverId);
        List<String> problems = drivers.onlineProblems(p);
        if (!problems.isEmpty() || !p.isOnline()) throw ApiException.badRequest("DRIVER_NOT_ELIGIBLE", "You cannot accept rides now: " + problems);
        o.setStatus("ACCEPTED");
        o.setRespondedAt(Instant.now());
        offers.save(o);
        r.setDriverUserId(driverId);
        r.setVehicleId(p.getActiveVehicleId());
        r.setStatus(LocalRide.ACCEPTED);
        r.setAcceptedAt(Instant.now());
        r.setRideOtp(Refs.digits(4));
        clearOtpTries(r);
        rides.save(r);
        live(r);
        notifications.notify(r.getCustomerUserId(), "RIDE_UPDATE", AuthService.params("message",
                "A driver accepted ride " + r.getRideRef() + " and is on the way."), "Ride", "{message}");
        return r;
    }

    @Transactional
    public void rejectOffer(Long driverId, Long offerId) {
        RideOffer o = offers.findById(offerId).filter(x -> x.getDriverUserId().equals(driverId)).orElseThrow(() -> ApiException.notFound("Ride request"));
        LocalRide r = rides.lock(o.getRideId()).orElseThrow();
        o = offers.findById(offerId).orElseThrow();
        if (!"OFFERED".equals(o.getStatus())) return;
        o.setStatus("REJECTED");
        o.setRespondedAt(Instant.now());
        offers.save(o);
        matching.dispatch(r, Instant.now());
    }

    private LocalRide driverRide(Long driverId, Long rideId) {
        return rides.lock(rideId).filter(x -> driverId.equals(x.getDriverUserId())).orElseThrow(() -> ApiException.notFound("Ride"));
    }

    @Transactional
    public LocalRide arrived(Long driverId, Long rideId) {
        LocalRide r = driverRide(driverId, rideId);
        if (!LocalRide.ACCEPTED.equals(r.getStatus())) throw ApiException.conflict("INVALID_RIDE_STATE", "Ride is " + r.getStatus());
        r.setStatus(LocalRide.ARRIVED);
        r.setArrivedAt(Instant.now());
        notifications.notify(r.getCustomerUserId(), "RIDE_UPDATE", AuthService.params("message", "Your driver has arrived. Share the ride OTP to start."), "Ride", "{message}");
        return live(rides.save(r));
    }

    private static void clearOtpTries(LocalRide r) {
        r.setOtpFailedCount(0);
        r.setOtpBlockedUntil(null);
    }

    /** Wrong start OTPs are limited (Admin settings), so a driver cannot guess the code. */
    private void checkStartOtp(LocalRide r, String otp) {
        Instant now = Instant.now();
        if (r.getOtpBlockedUntil() != null) {
            if (r.getOtpBlockedUntil().isAfter(now)) throw tooManyOtpTries(r, now);
            clearOtpTries(r);
        }
        if (otp != null && otp.equals(r.getRideOtp())) {
            clearOtpTries(r);
            return;
        }
        if (otp != null && !otp.isBlank()) {
            r.setOtpFailedCount(r.getOtpFailedCount() + 1);
            if (r.getOtpFailedCount() >= settings.getInt("localride.start_otp.max_attempts", 5)) {
                r.setOtpBlockedUntil(now.plus(Duration.ofMinutes(settings.getInt("localride.start_otp.wait_minutes", 2))));
            }
            rides.save(r);
            if (r.getOtpBlockedUntil() != null) throw tooManyOtpTries(r, now);
        }
        throw ApiException.badRequest("WRONG_RIDE_OTP", "Ride OTP is wrong. Ask the customer for the OTP.");
    }

    private static ApiException tooManyOtpTries(LocalRide r, Instant now) {
        long minutes = Math.max(1, (Duration.between(now, r.getOtpBlockedUntil()).getSeconds() + 59) / 60);
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_OTP_TRIES",
                "Too many wrong OTPs. Try again in " + minutes + (minutes == 1 ? " minute" : " minutes") + " with the OTP the customer sees.");
    }

    @Transactional(noRollbackFor = ApiException.class) // wrong OTP tries stay counted
    public LocalRide start(Long driverId, Long rideId, String otp) {
        LocalRide r = driverRide(driverId, rideId);
        if (!LocalRide.ARRIVED.equals(r.getStatus()) && !LocalRide.ACCEPTED.equals(r.getStatus())) {
            throw ApiException.conflict("INVALID_RIDE_STATE", "Ride is " + r.getStatus());
        }
        checkStartOtp(r, otp);
        Instant now = Instant.now();
        if (r.getArrivedAt() == null) r.setArrivedAt(now);
        r.setStatus(LocalRide.STARTED);
        r.setStartedAt(now);
        rides.save(r);
        live(r);
        DriverProfile p = profiles.findById(driverId).orElseThrow();
        addPoint(r.getId(), p.getCurrentLat() != null ? p.getCurrentLat() : r.getPickupLat(), p.getCurrentLng() != null ? p.getCurrentLng() : r.getPickupLng(), now);
        return r;
    }

    /** End of trip: final fare from the recorded route (or the estimate when the route is too short to trust). */
    @Transactional
    public LocalRide complete(Long driverId, Long rideId) {
        return completeAt(driverId, rideId, Instant.now());
    }

    @Transactional
    public LocalRide completeAt(Long driverId, Long rideId, Instant now) {
        LocalRide r = driverRide(driverId, rideId);
        if (!LocalRide.STARTED.equals(r.getStatus())) throw ApiException.conflict("INVALID_RIDE_STATE", "Ride is " + r.getStatus());
        DriverProfile p = profiles.findById(driverId).orElseThrow();
        if (p.getCurrentLat() != null) addPoint(r.getId(), p.getCurrentLat(), p.getCurrentLng(), now);
        List<RideLocationPoint> path = points.findByRideIdOrderByRecordedAtAsc(r.getId());
        double pathKm = 0;
        for (int i = 1; i < path.size(); i++) {
            pathKm += GeoUtils.distanceKm(path.get(i - 1).getLat(), path.get(i - 1).getLng(), path.get(i).getLat(), path.get(i).getLng());
        }
        double km = pathKm >= 0.3 ? pathKm : r.getEstDistanceKm().doubleValue();
        int minutes = (int) Math.max(1, Math.ceil(Duration.between(r.getStartedAt(), now).getSeconds() / 60.0));
        int waiting = (int) Math.max(0, Duration.between(r.getArrivedAt(), r.getStartedAt()).getSeconds() / 60);
        // Unpaid cancellation fees from this customer's earlier rides are added once, here.
        List<LocalRide> dues = rides.findByCustomerUserIdAndCancellationFeeGreaterThanAndFeeSettledFalse(r.getCustomerUserId(), BigDecimal.ZERO);
        BigDecimal duesTotal = dues.stream().map(LocalRide::getCancellationFee).reduce(BigDecimal.ZERO, BigDecimal::add);
        FareConfig f = fares.findByCityIdAndVehicleType(r.getCityId(), r.getVehicleType()).orElseThrow();
        FareBreakdown fb = FareCalculator.calculate(f, round2(km), minutes, waiting, r.getStartedAt().atZone(DriverService.IST).toLocalTime(), duesTotal);
        if (r.isFirstRideFree()) {
            fb = fb.firstRideFree(r.getFirstRideCap());
            r.setFirstRideDiscount(fb.firstRideDiscount());
        }
        for (LocalRide d : dues) {
            d.setFeeSettled(true);
            rides.save(d);
            if (d.getFeeDriverUserId() != null) {
                earnings.add(d.getFeeDriverUserId(), "CANCELLATION_COMPENSATION", d.getCancellationFee(), "NA", "LOCAL", d.getId(),
                        "FEE:" + d.getId(), "Customer cancellation fee for ride " + d.getRideRef(), true, null);
            }
        }
        r.setFinalDistanceKm(BigDecimal.valueOf(km).setScale(2, RoundingMode.HALF_UP));
        r.setFinalMinutes(minutes);
        r.setWaitingMinutes(waiting);
        r.setPreviousDues(duesTotal);
        r.setFinalFare(fb.total());
        r.setFareBreakdown(fb.toJson());
        r.setStatus(LocalRide.COMPLETED);
        r.setCompletedAt(now);
        if (r.getFinalFare().signum() == 0) { // free first ride: nothing to collect, and the driver sees it in the ride list
            r.setPaymentStatus("PAID");
            earnings.add(driverId, "RIDE_EARNING", BigDecimal.ZERO, "NA", "LOCAL", r.getId(), r.getRideRef(), "First ride free", true, null);
        }
        rides.save(r);
        live(r);
        notifications.notify(r.getCustomerUserId(), "RIDE_UPDATE", AuthService.params("message",
                "Ride " + r.getRideRef() + " completed. Fare: Rs " + r.getFinalFare() + "."), "Ride completed", "{message}");
        return r;
    }

    /** Driver confirms the customer paid in cash. */
    @Transactional
    public LocalRide cashCollected(Long driverId, Long rideId) {
        LocalRide r = driverRide(driverId, rideId);
        if (!LocalRide.COMPLETED.equals(r.getStatus())) throw ApiException.conflict("RIDE_NOT_COMPLETED", "Complete the ride first");
        if ("PAID".equals(r.getPaymentStatus())) return r;
        Payment p = payments.create(r.getCustomerUserId(), PURPOSE, r.getId(), r.getFinalFare(), "CASH", "LR-CASH-" + r.getId());
        payments.completeCash(p.getPaymentRef(), driverId);
        return rides.findById(rideId).orElseThrow();
    }

    /** Driver cancellation: penalty (Admin-set) and the ride goes back to searching for another driver. */
    @Transactional
    public LocalRide driverCancel(Long driverId, Long rideId, String reason) {
        LocalRide r = driverRide(driverId, rideId);
        if (!LocalRide.ACCEPTED.equals(r.getStatus()) && !LocalRide.ARRIVED.equals(r.getStatus())) {
            throw ApiException.conflict("INVALID_RIDE_STATE", "Only rides that have not started can be cancelled");
        }
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason");
        FareConfig f = fares.findByCityIdAndVehicleType(r.getCityId(), r.getVehicleType()).orElse(null);
        if (f != null && f.getDriverCancelPenalty().signum() > 0) {
            earnings.add(driverId, "DRIVER_CANCEL_PENALTY", f.getDriverCancelPenalty().negate(), "NA", "LOCAL", r.getId(),
                    "DCP:" + r.getId(), "Cancelled accepted ride: " + reason, true, null);
        }
        offers.findByRideIdAndStatus(r.getId(), "ACCEPTED").forEach(o -> { o.setStatus("CANCELLED"); offers.save(o); });
        audit.record(driverId, "RIDE_DRIVER_CANCELLED", "LOCAL_RIDE", r.getId(), r.getStatus(), LocalRide.SEARCHING, reason);
        r.setDriverUserId(null);
        r.setVehicleId(null);
        r.setAcceptedAt(null);
        r.setArrivedAt(null);
        r.setRideOtp(null);
        r.setStatus(LocalRide.SEARCHING);
        rides.save(r);
        live(r);
        notifications.notify(r.getCustomerUserId(), "RIDE_UPDATE", AuthService.params("message",
                "Your driver cancelled. We are finding another driver for ride " + r.getRideRef() + "."), "Ride", "{message}");
        matching.dispatch(r, Instant.now());
        return r;
    }

    /** Admin cancellation: no fee for anyone; reason is audited. */
    @Transactional
    public LocalRide adminCancel(Long rideId, String reason, Long adminId) {
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason");
        LocalRide r = rides.lock(rideId).orElseThrow(() -> ApiException.notFound("Ride"));
        if (!LocalRide.ACTIVE.contains(r.getStatus())) throw ApiException.conflict("RIDE_NOT_ACTIVE", "Ride is already " + r.getStatus());
        String old = r.getStatus();
        cancelOpenOffers(r.getId());
        r.setStatus(LocalRide.CANCELLED_BY_ADMIN);
        r.setCancelledAt(Instant.now());
        r.setCancelledBy("ADMIN");
        r.setCancelReason(reason);
        rides.save(r);
        live(r);
        audit.record(adminId, "RIDE_ADMIN_CANCELLED", "LOCAL_RIDE", rideId, old, r.getStatus(), reason);
        notifications.notify(r.getCustomerUserId(), "RIDE_UPDATE", AuthService.params("message", "Ride " + r.getRideRef() + " was cancelled by support: " + reason), "Ride", "{message}");
        if (r.getDriverUserId() != null) notifications.notify(r.getDriverUserId(), "RIDE_UPDATE", AuthService.params("message", "Ride " + r.getRideRef() + " was cancelled by support."), "Ride", "{message}");
        return r;
    }

    private void cancelOpenOffers(Long rideId) {
        offers.findByRideIdAndStatus(rideId, "OFFERED").forEach(o -> { o.setStatus("CANCELLED"); o.setRespondedAt(Instant.now()); offers.save(o); });
    }

    // ------------------------------------------------------------------ location + payments

    private void addPoint(Long rideId, double lat, double lng, Instant t) {
        RideLocationPoint pt = new RideLocationPoint();
        pt.setRideId(rideId);
        pt.setLat(lat);
        pt.setLng(lng);
        pt.setRecordedAt(t);
        points.save(pt);
    }

    /** Called for every driver location update: the route of a started ride is recorded for the final fare. */
    @Override
    public void onLocation(Long driverUserId, double lat, double lng) {
        for (LocalRide r : rides.findByDriverUserIdAndStatusIn(driverUserId, Set.of(LocalRide.STARTED))) {
            addPoint(r.getId(), lat, lng, Instant.now());
        }
    }

    /**
     * Live status to the customer and the driver (/user/queue/ride). Only ids and status: apps reload the details
     * through the REST API, which checks who may see what. Never throws.
     */
    private LocalRide live(LocalRide r) {
        Map<String, Object> event = new java.util.LinkedHashMap<>();
        event.put("type", "LOCAL_RIDE");
        event.put("rideId", r.getId());
        event.put("rideRef", r.getRideRef());
        event.put("status", r.getStatus());
        realtime.publishToUser(r.getCustomerUserId(), "ride", event);
        if (r.getDriverUserId() != null) realtime.publishToUser(r.getDriverUserId(), "ride", event);
        return r;
    }

    @Override public String purpose() { return PURPOSE; }

    @Override
    public boolean onSuccess(Payment payment) {
        LocalRide r = rides.findById(payment.getReferenceId()).orElse(null);
        if (r == null || r.getDriverUserId() == null) return false;
        if ("PAID".equals(r.getPaymentStatus())) return payment.getId().equals(r.getPaymentId());
        r.setPaymentStatus("PAID");
        r.setPaymentId(payment.getId());
        r.setPaymentMethod(payment.getMethod());
        rides.save(r);
        live(r);
        boolean cash = "CASH".equals(payment.getMethod());
        String mode = cash ? "CASH" : "ONLINE";
        BigDecimal driverShare = r.getFinalFare().subtract(r.getPreviousDues());
        earnings.add(r.getDriverUserId(), "RIDE_EARNING", driverShare, mode, "LOCAL", r.getId(), r.getRideRef(), "Ride fare", true, null);
        if (cash) {
            earnings.add(r.getDriverUserId(), "CASH_COLLECTED", r.getFinalFare().negate(), "CASH", "LOCAL", r.getId(), r.getRideRef(),
                    "Cash already with driver", true, null);
        }
        BigDecimal pct = settings.getDecimal("localride.commission_percent", BigDecimal.ZERO);
        if (pct.signum() > 0) {
            earnings.add(r.getDriverUserId(), "COMMISSION", payments.percentOf(driverShare, pct).negate(), mode, "LOCAL", r.getId(),
                    r.getRideRef(), "Platform commission " + pct + "%", true, null);
        }
        return true;
    }

    @Override
    public void onFailure(Payment payment) {
        // Ride stays UNPAID; the customer can try again or pay cash.
    }

    private static double round2(double v) { return Math.round(v * 100.0) / 100.0; }

    private static String cut(String s, int max) { return s == null ? null : (s.length() > max ? s.substring(0, max) : s); }
}
