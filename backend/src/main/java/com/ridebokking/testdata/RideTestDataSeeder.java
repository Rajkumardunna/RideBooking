package com.ridebokking.testdata;

import com.ridebokking.driver.*;
import com.ridebokking.driver.DriverRepositories.*;
import com.ridebokking.friendlyride.FrTrip;
import com.ridebokking.friendlyride.FriendlyRideRepositories.FrTripRepository;
import com.ridebokking.friendlyride.FriendlyRideService;
import com.ridebokking.geo.City;
import com.ridebokking.geo.GeoRepositories.CityRepository;
import com.ridebokking.localride.FareConfig;
import com.ridebokking.localride.LocalRideRepositories.FareConfigRepository;
import com.ridebokking.user.Role;
import com.ridebokking.user.User;
import com.ridebokking.user.UserRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * TESTING ONLY: drivers, vehicles, documents, subscription plans, fares, bonus plans and FriendlyRide trips.
 * 9000000030 bike, 31 auto, 32 cab: approved, online near the Hyderabad centre, trial active.
 * 9000000033 carpool driver with a car and FriendlyRide trips. 9000000034 waiting for verification.
 * The documents are small placeholder PDFs that say "TEST DOCUMENT". Safe to run many times.
 */
@Component
@Profile("testing")
@Order(30)
public class RideTestDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(RideTestDataSeeder.class);
    private static final byte[] PLACEHOLDER = ("%PDF-1.4\n% RideBooking TEST DOCUMENT - not a real document\n%%EOF\n").getBytes(StandardCharsets.US_ASCII);

    private final UserRepository users;
    private final CityRepository cities;
    private final DriverProfileRepository profiles;
    private final VehicleRepository vehicles;
    private final VerificationDocumentRepository docs;
    private final SubscriptionPlanRepository plans;
    private final DriverSubscriptionRepository subs;
    private final BonusPlanRepository bonusPlans;
    private final FareConfigRepository fares;
    private final FrTripRepository trips;
    private final DocumentStorage storage;
    private final FriendlyRideService friendly;

    public RideTestDataSeeder(UserRepository users, CityRepository cities, DriverProfileRepository profiles, VehicleRepository vehicles,
                              VerificationDocumentRepository docs, SubscriptionPlanRepository plans, DriverSubscriptionRepository subs,
                              BonusPlanRepository bonusPlans, FareConfigRepository fares, FrTripRepository trips, DocumentStorage storage,
                              FriendlyRideService friendly) {
        this.users = users;
        this.cities = cities;
        this.profiles = profiles;
        this.vehicles = vehicles;
        this.docs = docs;
        this.plans = plans;
        this.subs = subs;
        this.bonusPlans = bonusPlans;
        this.fares = fares;
        this.trips = trips;
        this.storage = storage;
        this.friendly = friendly;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        City hyd = cities.findByCodeIgnoreCase("HYD").orElse(null);
        City vja = cities.findByCodeIgnoreCase("VJA").orElse(null);
        if (hyd == null || vja == null) {
            log.warn("Ride test data skipped: test cities HYD/VJA not found");
            return;
        }
        if (plans.findAll().stream().noneMatch(p -> p.getTrialDays() > 0)) { // V42 brings monthly plans without a trial
            plan("BIKE", "Bike Weekly", "99", 7, 0);
            plan("BIKE", "Bike Monthly", "349", 30, 15);
            plan("AUTO", "Auto Weekly", "149", 7, 0);
            plan("AUTO", "Auto Monthly", "499", 30, 15);
            plan("CAB", "Cab Weekly", "249", 7, 0);
            plan("CAB", "Cab Monthly", "899", 30, 15);
        }
        if (fares.findAll().isEmpty()) {
            for (City c : List.of(hyd, vja)) {
                fare(c.getId(), "BIKE", "20", "6", "1", "30", "8", "3", "1", "15", "10");
                fare(c.getId(), "AUTO", "30", "12", "1.5", "40", "10", "3", "1.5", "25", "20");
                fare(c.getId(), "CAB", "50", "16", "2", "100", "20", "3", "2", "50", "40");
            }
        }
        if (bonusPlans.findAll().isEmpty()) {
            for (String t : List.of("BIKE", "AUTO", "CAB")) {
                BonusPlan b = new BonusPlan();
                b.setVehicleType(t);
                b.setCityId(hyd.getId());
                b.setName(t + " monthly target (test)");
                b.setRideTarget(t.equals("CAB") ? 100 : 150);
                b.setBonusAmount(new BigDecimal(t.equals("BIKE") ? "1000" : t.equals("AUTO") ? "1500" : "2500"));
                b.setMinRating(new BigDecimal("4.0"));
                LocalDate first = LocalDate.now(DriverService.IST).withDayOfMonth(1);
                b.setValidFrom(first);
                b.setValidTo(first.plusMonths(1).minusDays(1));
                bonusPlans.save(b);
            }
        }
        localDriver(TestAccounts.DRIVER_BIKE, hyd, "BIKE", "TS09TB0030", "Hero", "Splendor", "Black", 2, 17.4010, 78.4710);
        localDriver(TestAccounts.DRIVER_AUTO, hyd, "AUTO", "TS09TA0031", "Bajaj", "RE Auto", "Yellow", 3, 17.4030, 78.4690);
        localDriver(TestAccounts.DRIVER_CAB, hyd, "CAB", "TS09TC0032", "Maruti", "Dzire", "White", 4, 17.3990, 78.4730);
        carpoolDriver(hyd, vja);
        pendingDriver(hyd);
        log.info("Ride test data ready: drivers 9000000030-34, fares HYD/VJA, plans, bonus plans, FriendlyRide trips. TESTING ONLY.");
    }

    private void plan(String type, String name, String amount, int days, int trial) {
        SubscriptionPlan p = new SubscriptionPlan();
        p.setVehicleType(type);
        p.setName(name);
        p.setAmount(new BigDecimal(amount));
        p.setDurationDays(days);
        p.setTrialDays(trial);
        plans.save(p);
    }

    private void fare(Long cityId, String type, String base, String perKm, String perMin, String min, String booking,
                      String freeWait, String waitPerMin, String cancelFee, String driverPenalty) {
        FareConfig f = new FareConfig();
        f.setCityId(cityId);
        f.setVehicleType(type);
        f.setBaseFare(new BigDecimal(base));
        f.setPerKm(new BigDecimal(perKm));
        f.setPerMinute(new BigDecimal(perMin));
        f.setMinimumFare(new BigDecimal(min));
        f.setBookingFee(new BigDecimal(booking));
        f.setPeakMultiplier(new BigDecimal("1.25"));
        f.setPeakHours("08:00-11:00,17:00-21:00");
        f.setNightMultiplier(new BigDecimal("1.5"));
        f.setNightStart(LocalTime.of(23, 0));
        f.setNightEnd(LocalTime.of(5, 0));
        f.setFreeWaitingMinutes(Integer.parseInt(freeWait));
        f.setWaitingPerMinute(new BigDecimal(waitPerMin));
        f.setCustomerCancelFee(new BigDecimal(cancelFee));
        f.setFreeCancelSeconds(120);
        f.setDriverCancelPenalty(new BigDecimal(driverPenalty));
        fares.save(f);
    }

    private Optional<User> driverUser(String phone) {
        return users.findByPhone(phone);
    }

    private DriverProfile profile(User u, City city, String status) {
        DriverProfile p = profiles.findById(u.getId()).orElseGet(() -> {
            DriverProfile n = new DriverProfile();
            n.setUserId(u.getId());
            return n;
        });
        p.setCityId(city.getId());
        p.setStatus(status);
        if (DriverProfile.APPROVED.equals(status)) {
            p.setApprovedAt(Instant.now());
            u.getRoles().add(Role.DRIVER);
            users.save(u);
        }
        p.setSubmittedAt(Instant.now());
        return profiles.save(p);
    }

    private void doc(String ownerType, Long ownerId, Long userId, String type, String number, LocalDate expires, String status) {
        DocumentStorage.Stored s = storage.storeBytes(PLACEHOLDER);
        VerificationDocument d = new VerificationDocument();
        d.setOwnerType(ownerType);
        d.setOwnerId(ownerId);
        d.setUserId(userId);
        d.setDocType(type);
        d.setDocNumber(number);
        d.setStoredName(s.storedName());
        d.setOriginalName("test-" + type.toLowerCase() + ".pdf");
        d.setContentType(s.contentType());
        d.setFileSize(s.size());
        d.setExpiresOn(expires);
        d.setStatus(status);
        if ("APPROVED".equals(status)) d.setReviewedAt(Instant.now());
        docs.save(d);
    }

    private void driverDocs(Long userId, String status) {
        LocalDate in3y = LocalDate.now(DriverService.IST).plusYears(3);
        doc("DRIVER", userId, userId, "IDENTITY", "TEST-ID-" + userId, null, status);
        doc("DRIVER", userId, userId, "DRIVING_LICENCE", "TS-TEST-DL-" + userId, in3y, status);
    }

    private Vehicle vehicle(Long owner, String type, String reg, String make, String model, String color, int seats) {
        Vehicle v = new Vehicle();
        v.setOwnerUserId(owner);
        v.setVehicleType(type);
        v.setRegistrationNumber(reg);
        v.setMake(make);
        v.setModel(model);
        v.setColor(color);
        v.setSeats(seats);
        v.setStatus("APPROVED");
        v.setReviewedAt(Instant.now());
        vehicles.save(v);
        LocalDate in1y = LocalDate.now(DriverService.IST).plusYears(1);
        doc("VEHICLE", v.getId(), owner, "VEHICLE_RC", reg, LocalDate.now(DriverService.IST).plusYears(10), "APPROVED");
        doc("VEHICLE", v.getId(), owner, "INSURANCE", "TEST-INS-" + reg, in1y, "APPROVED");
        if (!"BIKE".equals(type) && !"CAR".equals(type)) doc("VEHICLE", v.getId(), owner, "PERMIT", "TEST-PER-" + reg, in1y, "APPROVED");
        if ("CAB".equals(type)) doc("VEHICLE", v.getId(), owner, "FITNESS", "TEST-FIT-" + reg, in1y, "APPROVED");
        return v;
    }

    private void localDriver(String phone, City city, String type, String reg, String make, String model, String color, int seats,
                             double lat, double lng) {
        User u = driverUser(phone).orElse(null);
        if (u == null || profiles.existsById(u.getId())) return;
        DriverProfile p = profile(u, city, DriverProfile.APPROVED);
        driverDocs(u.getId(), "APPROVED");
        Vehicle v = vehicle(u.getId(), type, reg, make, model, color, seats);
        p.setActiveVehicleId(v.getId());
        p.setOnline(true);
        p.setCurrentLat(lat);
        p.setCurrentLng(lng);
        p.setLocationUpdatedAt(Instant.now());
        p.setTrialUsed(true);
        profiles.save(p);
        SubscriptionPlan trialPlan = plans.findByVehicleTypeAndActiveTrueOrderByAmountAsc(type).stream()
                .filter(x -> x.getTrialDays() > 0).findFirst().orElse(null);
        DriverSubscription s = new DriverSubscription();
        s.setDriverUserId(u.getId());
        s.setPlanId(trialPlan == null ? null : trialPlan.getId());
        s.setKind("TRIAL");
        s.setStatus("ACTIVE");
        s.setStartAt(Instant.now());
        s.setEndAt(Instant.now().plus(Duration.ofDays(trialPlan == null ? 15 : trialPlan.getTrialDays())));
        s.setNote("Free trial (test data)");
        subs.save(s);
    }

    private void carpoolDriver(City hyd, City vja) {
        User u = driverUser(TestAccounts.DRIVER_CARPOOL).orElse(null);
        if (u == null || profiles.existsById(u.getId())) return;
        DriverProfile p = profile(u, hyd, DriverProfile.APPROVED);
        driverDocs(u.getId(), "APPROVED");
        Vehicle car = vehicle(u.getId(), "CAR", "TS09TK0033", "Hyundai", "i20", "Silver", 5);
        p.setActiveVehicleId(car.getId());
        profiles.save(p);
        BigDecimal km = friendly.distanceBetween(hyd, vja);
        BigDecimal max = friendly.maxSeatPrice(km);
        BigDecimal price = new BigDecimal("450").min(max);
        ZonedDateTime tomorrow = LocalDate.now(DriverService.IST).plusDays(1).atTime(7, 0).atZone(DriverService.IST);
        trip(u.getId(), car.getId(), hyd, vja, "Ameerpet Metro", "Benz Circle", tomorrow.toInstant(), 3, price, km);
        trip(u.getId(), car.getId(), vja, hyd, "Benz Circle", "Ameerpet Metro", tomorrow.plusDays(1).withHour(16).toInstant(), 3, price, km);
        trip(u.getId(), car.getId(), hyd, vja, "LB Nagar", "Benz Circle", tomorrow.plusDays(2).withHour(6).toInstant(), 2, price, km);
    }

    private void trip(Long driver, Long vehicle, City from, City to, String fromText, String toText, Instant dep, int seats,
                      BigDecimal price, BigDecimal km) {
        FrTrip t = new FrTrip();
        t.setDriverUserId(driver);
        t.setVehicleId(vehicle);
        t.setFromCityId(from.getId());
        t.setToCityId(to.getId());
        t.setFromText(fromText);
        t.setToText(toText);
        t.setDepartureAt(dep);
        t.setTotalSeats(seats);
        t.setAvailableSeats(seats);
        t.setSeatPrice(price);
        t.setDistanceKm(km);
        t.setStatus("OPEN");
        t.setNotes("Test trip. Cost sharing only.");
        trips.save(t);
    }

    private void pendingDriver(City hyd) {
        User u = driverUser(TestAccounts.DRIVER_PENDING).orElse(null);
        if (u == null || profiles.existsById(u.getId())) return;
        profile(u, hyd, DriverProfile.PENDING);
        driverDocs(u.getId(), "SUBMITTED");
        Vehicle v = new Vehicle();
        v.setOwnerUserId(u.getId());
        v.setVehicleType("AUTO");
        v.setRegistrationNumber("TS09TP0034");
        v.setMake("Piaggio");
        v.setModel("Ape");
        v.setColor("Green");
        v.setSeats(3);
        vehicles.save(v);
        LocalDate in1y = LocalDate.now(DriverService.IST).plusYears(1);
        doc("VEHICLE", v.getId(), u.getId(), "VEHICLE_RC", "TS09TP0034", in1y.plusYears(9), "SUBMITTED");
        doc("VEHICLE", v.getId(), u.getId(), "INSURANCE", "TEST-INS-34", in1y, "SUBMITTED");
        doc("VEHICLE", v.getId(), u.getId(), "PERMIT", "TEST-PER-34", in1y, "SUBMITTED");
    }
}
