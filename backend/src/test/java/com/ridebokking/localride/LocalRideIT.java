package com.ridebokking.localride;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.driver.DriverProfile;
import com.ridebokking.driver.LedgerEntry;
import com.ridebokking.localride.LocalRideRepositories.LocalRideRepository;
import com.ridebokking.localride.LocalRideRepositories.RideOfferRepository;
import com.ridebokking.ride.RideITBase;
import com.ridebokking.ride.RideRepositories.TripShareRepository;
import com.ridebokking.testdata.TestAccounts;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/**
 * LocalRide end-to-end tests. Each test uses its own zone inside the Hyderabad service area
 * (centre 17.40, 78.47, radius 25 km) at least 10 km from other zones and from the centre.
 */
class LocalRideIT extends RideITBase {

    @Autowired MatchingService matching;
    @Autowired LocalRideService service;
    @Autowired LocalRideRepository rides;
    @Autowired RideOfferRepository offers;
    @Autowired TripShareRepository shares;
    @Autowired SettingsService settings;

    private long book(String token, String type, double pLat, double pLng, double dLat, double dLng) throws Exception {
        ResultActions r = postJson("/api/localride/rides", token, Map.of("vehicleType", type, "pickupLat", pLat, "pickupLng", pLng,
                "dropLat", dLat, "dropLng", dLng, "pickupAddress", "Test pickup", "dropAddress", "Test drop", "paymentMethod", "CASH"))
                .andExpect(status().isOk());
        return readLong(r, "$.ride.id");
    }

    private List<RideOffer> offersOf(long rideId) { return offers.findByRideIdOrderByOfferedAtAsc(rideId); }

    @Test
    void estimateRejectsPointsOutsideTheServiceArea() throws Exception {
        String c = login(TestAccounts.CUSTOMER_3);
        postJson("/api/localride/estimate", c, Map.of("pickupLat", 17.0, "pickupLng", 78.0, "dropLat", 17.40, "dropLng", 78.47))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PICKUP_OUTSIDE_SERVICE_AREA"));
        // Pickup in Hyderabad, drop in Vijayawada: LocalRide is for trips inside one city
        postJson("/api/localride/estimate", c, Map.of("pickupLat", 17.40, "pickupLng", 78.47, "dropLat", 16.506, "dropLng", 80.648))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DROP_OUTSIDE_SERVICE_AREA"));
        // Drop just outside the 25 km circle
        postJson("/api/localride/estimate", c, Map.of("pickupLat", 17.40, "pickupLng", 78.47, "dropLat", 17.70, "dropLng", 78.47))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DROP_OUTSIDE_SERVICE_AREA"));
        ResultActions ok = postJson("/api/localride/estimate", c, Map.of("pickupLat", 17.40, "pickupLng", 78.47, "dropLat", 17.43, "dropLng", 78.50))
                .andExpect(status().isOk());
        List<String> types = read(ok, "$.options[*].vehicleType");
        assertEquals(List.of("AUTO", "BIKE", "CAB"), types);
        List<Double> totals = read(ok, "$.options[*].fare.total");
        assertTrue(totals.stream().allMatch(t -> t >= 30));
        // booking a ride is refused the same way
        postJson("/api/localride/rides", c, Map.of("vehicleType", "BIKE", "pickupLat", 17.0, "pickupLng", 78.0, "dropLat", 17.40, "dropLng", 78.47))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PICKUP_OUTSIDE_SERVICE_AREA"));
    }

    @Test
    void matchingPicksNearestEligibleDriverThenNextOnTimeoutThenNoDriver() throws Exception {
        // Zone: north (17.52, 78.47)
        double lat = 17.52, lng = 78.47;
        var offline = newDriver("CAB", "HYD", lat + 0.0005, lng, false, true, true);
        var unsubscribed = newDriver("CAB", "HYD", lat + 0.0010, lng, true, false, true);
        var unapprovedVehicle = newDriver("CAB", "HYD", lat + 0.0015, lng, true, true, false);
        var wrongType = eligible("AUTO", lat + 0.0002, lng);
        var suspended = eligible("CAB", lat + 0.0003, lng);
        DriverProfile sp = profiles.findById(suspended.id()).orElseThrow();
        sp.setStatus(DriverProfile.SUSPENDED);
        profiles.save(sp);
        var near = eligible("CAB", lat + 0.0050, lng);   // ~0.55 km
        var far = eligible("CAB", lat + 0.0200, lng);    // ~2.2 km

        var customer = newUser("IT Customer match");
        long rideId = book(login(customer.phone()), "CAB", lat, lng, lat - 0.03, lng + 0.02);

        List<RideOffer> o = offersOf(rideId);
        assertEquals(1, o.size());
        assertEquals(near.id(), o.get(0).getDriverUserId(), "nearest eligible driver gets the first offer");
        for (var skipped : List.of(offline, unsubscribed, unapprovedVehicle, wrongType, suspended)) {
            assertNotEquals(skipped.id(), o.get(0).getDriverUserId());
        }

        // The driver does not answer: after the time limit the next nearest driver gets it.
        matching.expireOffers(Instant.now().plusSeconds(31));
        o = offersOf(rideId);
        assertEquals(2, o.size());
        assertEquals("EXPIRED", o.get(0).getStatus());
        assertEquals(far.id(), o.get(1).getDriverUserId());
        assertEquals("OFFERED", o.get(1).getStatus());

        // Nobody left: the ride ends as NO_DRIVER.
        matching.expireOffers(Instant.now().plusSeconds(62));
        assertEquals(LocalRide.NO_DRIVER, rides.findById(rideId).orElseThrow().getStatus());
        assertEquals(2, offersOf(rideId).size());
    }

    @Test
    void driverRejectMovesToNextDriverAndMaxAttemptsGivesNoDriver() throws Exception {
        // Zone: south-west (17.30, 78.34)
        double lat = 17.30, lng = 78.34;
        Long admin = users.findByPhone(TestAccounts.SUPER_ADMIN).orElseThrow().getId();
        String oldMax = settings.getString("localride.max_match_attempts", "5");
        try {
            settings.update("localride.max_match_attempts", "2", admin, "IT: limit attempts");
            var a = eligible("BIKE", lat + 0.001, lng);
            var b = eligible("BIKE", lat + 0.002, lng);
            var c = eligible("BIKE", lat + 0.003, lng);
            var customer = newUser("IT Customer reject");
            long rideId = book(login(customer.phone()), "BIKE", lat, lng, lat + 0.03, lng + 0.01);
            assertEquals(a.id(), offersOf(rideId).get(0).getDriverUserId());

            String aToken = login(a.phone());
            // The request tells the app how to ring (Admin settings) and how many seconds are left
            get("/api/driver/localride/offer", aToken).andExpect(status().isOk())
                    .andExpect(jsonPath("$.ring.tone").value("OLD_PHONE_BELL")).andExpect(jsonPath("$.ring.volume").value("ALARM"))
                    .andExpect(jsonPath("$.ring.vibrate").value(true)).andExpect(jsonPath("$.ring.fullScreen").value(true))
                    .andExpect(jsonPath("$.timeoutSeconds").value(30))
                    .andExpect(jsonPath("$.secondsLeft").value(org.hamcrest.Matchers.allOf(
                            org.hamcrest.Matchers.greaterThan(15), org.hamcrest.Matchers.lessThanOrEqualTo(30))));
            String su = login(TestAccounts.SUPER_ADMIN);
            putJson("/api/admin/settings/localride.ring.tone", su, Map.of("value", "LOUD", "reason", "IT"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_VALUE"));
            try {
                putJson("/api/admin/settings/localride.ring.tone", su, Map.of("value", "DIGITAL_RING", "reason", "IT")).andExpect(status().isOk());
                get("/api/driver/localride/offer", aToken).andExpect(jsonPath("$.ring.tone").value("DIGITAL_RING"));
                get("/api/driver/online/check", aToken).andExpect(status().isOk()).andExpect(jsonPath("$.ring.tone").value("DIGITAL_RING"));
            } finally {
                settings.update("localride.ring.tone", "OLD_PHONE_BELL", admin, "IT: restore");
            }
            long offerId = readLong(get("/api/driver/localride/offer", aToken).andExpect(status().isOk()), "$.offerId");
            postJson("/api/driver/localride/offers/" + offerId + "/reject", aToken, null).andExpect(status().isOk());
            assertEquals(b.id(), offersOf(rideId).get(1).getDriverUserId());

            matching.expireOffers(Instant.now().plusSeconds(31));
            LocalRide r = rides.findById(rideId).orElseThrow();
            assertEquals(LocalRide.NO_DRIVER, r.getStatus(), "third driver is not tried after 2 attempts");
            assertTrue(offersOf(rideId).stream().noneMatch(x -> x.getDriverUserId().equals(c.id())));
        } finally {
            settings.update("localride.max_match_attempts", oldMax, admin, "IT: restore");
        }
    }

    @Test
    void fullLifecycleWithOtpCashLedgerRatingsAndShare() throws Exception {
        // Zone: south (17.28, 78.47)
        double lat = 17.28, lng = 78.47;
        var driver = eligible("BIKE", lat + 0.001, lng);
        var customer = newUser("IT Customer life");
        String cTok = login(customer.phone());
        String dTok = login(driver.phone());

        long rideId = book(cTok, "BIKE", lat, lng, lat + 0.02, lng + 0.02);
        // second active ride is refused
        postJson("/api/localride/rides", cTok, Map.of("vehicleType", "BIKE", "pickupLat", lat, "pickupLng", lng, "dropLat", lat + 0.02, "dropLng", lng))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RIDE_ALREADY_ACTIVE"));

        long offerId = readLong(get("/api/driver/localride/offer", dTok).andExpect(status().isOk()), "$.offerId");
        postJson("/api/driver/localride/offers/" + offerId + "/accept", dTok, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.ride.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.rideOtp").doesNotExist());

        // Rating is not allowed before completion
        postJson("/api/rides/ratings", cTok, Map.of("rideType", "LOCAL", "rideId", rideId, "rating", 5))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("RIDE_NOT_COMPLETED"));

        ResultActions view = get("/api/localride/rides/" + rideId, cTok).andExpect(status().isOk());
        String otp = read(view, "$.rideOtp");
        assertNotNull(otp);
        assertEquals(4, otp.length());
        assertNotNull(read(view, "$.person.name"));
        assertNotNull(read(view, "$.etaMinutes"));

        // Trip share link works without login and shows no phone numbers
        postJson("/api/rides/share", cTok, Map.of("rideType", "LOCAL", "rideId", rideId, "contactName", "Friend")).andExpect(status().isOk());
        String token = shares.findByUserIdOrderByCreatedAtDesc(customer.id()).get(0).getToken();
        String pub = get("/api/public/share/" + token, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED")).andReturn().getResponse().getContentAsString();
        assertFalse(pub.contains(driver.phone()) || pub.contains(customer.phone()));

        postJson("/api/driver/localride/rides/" + rideId + "/arrived", dTok, null).andExpect(status().isOk());
        postJson("/api/driver/localride/rides/" + rideId + "/start", dTok, Map.of("otp", otp.equals("0000") ? "1111" : "0000"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("WRONG_RIDE_OTP"));
        // Wrong tries are limited: the 5th one starts a wait, and then even the right OTP is refused until the wait is over
        String wrong = otp.equals("0000") ? "1111" : "0000";
        for (int i = 2; i <= 4; i++) {
            postJson("/api/driver/localride/rides/" + rideId + "/start", dTok, Map.of("otp", wrong)).andExpect(status().isBadRequest());
        }
        for (String o : new String[] {wrong, otp}) {
            postJson("/api/driver/localride/rides/" + rideId + "/start", dTok, Map.of("otp", o))
                    .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("TOO_MANY_OTP_TRIES"));
        }
        LocalRide blocked = rides.findById(rideId).orElseThrow();
        blocked.setOtpBlockedUntil(java.time.Instant.now().minusSeconds(1));
        rides.save(blocked);
        postJson("/api/driver/localride/rides/" + rideId + "/start", dTok, Map.of("otp", otp))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("STARTED"));
        // the customer cannot cancel a started ride
        postJson("/api/localride/rides/" + rideId + "/cancel", cTok, Map.of("reason", "x"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RIDE_ALREADY_STARTED"));

        // Driver moves; the route is recorded for the final fare
        postJson("/api/driver/location", dTok, Map.of("lat", lat + 0.01, "lng", lng + 0.01)).andExpect(status().isOk());
        postJson("/api/driver/location", dTok, Map.of("lat", lat + 0.02, "lng", lng + 0.02)).andExpect(status().isOk());

        ResultActions done = postJson("/api/driver/localride/rides/" + rideId + "/complete", dTok, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        double finalFare = ((Number) read(done, "$.finalFare")).doubleValue();
        assertTrue(finalFare >= 30, "minimum BIKE fare in HYD test data is 30");
        get("/api/localride/rides/" + rideId, cTok).andExpect(jsonPath("$.rideOtp").doesNotExist());

        // Finished but not paid: shown apart from the paid rides
        get("/api/driver/earnings?period=MONTHLY", dTok).andExpect(status().isOk())
                .andExpect(jsonPath("$.completedRides").value(0)).andExpect(jsonPath("$.unpaidRides").value(1));

        // Cash
        postJson("/api/driver/localride/rides/" + rideId + "/cash-collected", dTok, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("PAID"));
        postJson("/api/driver/localride/rides/" + rideId + "/cash-collected", dTok, null).andExpect(status().isOk()); // safe to repeat
        Map<String, BigDecimal> entries = ledger.findByRideTypeAndRideId("LOCAL", rideId).stream()
                .collect(Collectors.toMap(LedgerEntry::getEntryType, LedgerEntry::getAmount));
        assertEquals(2, entries.size(), "exactly one earning and one cash entry: " + entries);
        assertEquals(0, entries.get("RIDE_EARNING").compareTo(BigDecimal.valueOf(finalFare)));
        assertEquals(0, entries.get("CASH_COLLECTED").compareTo(BigDecimal.valueOf(-finalFare)));

        // Ratings, both ways, only once
        postJson("/api/rides/ratings", cTok, Map.of("rideType", "LOCAL", "rideId", rideId, "rating", 5, "comment", "Good")).andExpect(status().isOk());
        postJson("/api/rides/ratings", cTok, Map.of("rideType", "LOCAL", "rideId", rideId, "rating", 4))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_RATED"));
        postJson("/api/rides/ratings", dTok, Map.of("rideType", "LOCAL", "rideId", rideId, "rating", 4)).andExpect(status().isOk());
        DriverProfile dp = profiles.findById(driver.id()).orElseThrow();
        assertEquals(1, dp.getRatingCount());
        assertEquals(0, dp.getRatingAvg().compareTo(new BigDecimal("5.00")));

        // A stranger cannot see the ride
        get("/api/localride/rides/" + rideId, login(TestAccounts.CUSTOMER_FEMALE)).andExpect(status().isNotFound());
        // Admin monitoring shows the route
        ResultActions adm = get("/api/admin/localride/rides/" + rideId, login(TestAccounts.SUPER_ADMIN)).andExpect(status().isOk());
        List<Object> route = read(adm, "$.route");
        assertTrue(route.size() >= 3);
    }

    @Test
    void inRideChatAndPhonesOnlyForParticipantsWhileLive() throws Exception {
        // Zone: north-east (17.52, 78.62)
        double lat = 17.52, lng = 78.62;
        var driver = eligible("BIKE", lat + 0.001, lng);
        var customer = newUser("IT Customer chat");
        String cTok = login(customer.phone());
        String dTok = login(driver.phone());
        long rideId = book(cTok, "BIKE", lat, lng, lat + 0.02, lng + 0.02);

        // Searching: no driver yet, chat is closed
        postJson("/api/localride/rides/" + rideId + "/messages", cTok, Map.of("text", "hello"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHAT_CLOSED"));

        long offerId = readLong(get("/api/driver/localride/offer", dTok).andExpect(status().isOk()), "$.offerId");
        postJson("/api/driver/localride/offers/" + offerId + "/accept", dTok, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.person.phone").value(customer.phone()));
        get("/api/localride/rides/" + rideId, cTok).andExpect(jsonPath("$.person.phone").value(driver.phone()));
        get("/api/driver/localride/current", dTok).andExpect(jsonPath("$.ride.pickupLat").value(lat))
                .andExpect(jsonPath("$.person.phone").value(customer.phone()));

        long first = readLong(postJson("/api/localride/rides/" + rideId + "/messages", cTok, Map.of("text", "  Near the gate  "))
                .andExpect(status().isOk()).andExpect(jsonPath("$.text").value("Near the gate"))
                .andExpect(jsonPath("$.mine").value(true)), "$.id");
        postJson("/api/driver/localride/rides/" + rideId + "/messages", dTok, Map.of("text", "Coming in 2 min")).andExpect(status().isOk());
        postJson("/api/driver/localride/rides/" + rideId + "/messages", dTok, Map.of("text", " "))
                .andExpect(status().isBadRequest());

        get("/api/driver/localride/rides/" + rideId + "/messages", dTok).andExpect(status().isOk())
                .andExpect(jsonPath("$.canSend").value(true))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].from").value("CUSTOMER"))
                .andExpect(jsonPath("$.items[0].mine").value(false))
                .andExpect(jsonPath("$.items[1].mine").value(true));
        get("/api/localride/rides/" + rideId + "/messages?after=" + first, cTok)
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].text").value("Coming in 2 min"));

        // A stranger can neither read nor write
        String other = login(TestAccounts.CUSTOMER_FEMALE);
        get("/api/localride/rides/" + rideId + "/messages", other).andExpect(status().isNotFound());
        postJson("/api/localride/rides/" + rideId + "/messages", other, Map.of("text", "x")).andExpect(status().isNotFound());

        // After the ride: history stays readable, sending is closed, phones are hidden
        String otp = rides.findById(rideId).orElseThrow().getRideOtp();
        postJson("/api/driver/localride/rides/" + rideId + "/arrived", dTok, null).andExpect(status().isOk());
        postJson("/api/driver/localride/rides/" + rideId + "/start", dTok, Map.of("otp", otp)).andExpect(status().isOk());
        postJson("/api/driver/localride/rides/" + rideId + "/complete", dTok, null).andExpect(status().isOk());
        get("/api/localride/rides/" + rideId + "/messages", cTok)
                .andExpect(jsonPath("$.canSend").value(false)).andExpect(jsonPath("$.items.length()").value(2));
        postJson("/api/localride/rides/" + rideId + "/messages", cTok, Map.of("text", "thanks"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHAT_CLOSED"));
        get("/api/localride/rides/" + rideId, cTok).andExpect(jsonPath("$.person.phone").doesNotExist());
    }

    @Test
    void firstRideIsFreeOnceAndTheDriverBearsIt() throws Exception {
        double lat = 17.30, lng = 78.55;
        var driver = eligible("BIKE", lat, lng);
        String dTok = login(driver.phone());
        String cTok = login(newUser("IT First Ride").phone());
        Map<String, Object> trip = Map.of("pickupLat", lat, "pickupLng", lng, "dropLat", lat + 0.02, "dropLng", lng + 0.02);
        settings.update("localride.first_ride_free.enabled", "true", null, "test");
        try {
            postJson("/api/localride/estimate", cTok, trip).andExpect(status().isOk())
                    .andExpect(jsonPath("$.firstRideText.en").value("Your first ride is free"))
                    .andExpect(jsonPath("$.options[0].fare.total").value(0.0)).andExpect(jsonPath("$.options[0].fare.firstRideDiscount").value(org.hamcrest.Matchers.greaterThan(0.0)));
            long rideId = book(cTok, "BIKE", lat, lng, lat + 0.02, lng + 0.02);
            settings.update("localride.first_ride_free.enabled", "false", null, "test"); // switched off after booking: the promise stays
            get("/api/driver/localride/offer", dTok).andExpect(jsonPath("$.estFare").value(0.0))
                    .andExpect(jsonPath("$.firstRideText.en").value("First ride of this customer: free. You get ₹0 for it."));
            finish(rideId, dTok, cTok).andExpect(jsonPath("$.finalFare").value(0.0)).andExpect(jsonPath("$.paymentStatus").value("PAID"))
                    .andExpect(jsonPath("$.firstRideDiscount").value(org.hamcrest.Matchers.greaterThanOrEqualTo(30.0)));
            List<LedgerEntry> entries = ledger.findByRideTypeAndRideId("LOCAL", rideId);
            assertEquals(1, entries.size());
            assertEquals(0, entries.get(0).getAmount().signum(), "no money for the driver, none from RideBooking");
            postJson("/api/driver/localride/rides/" + rideId + "/cash-collected", dTok, null).andExpect(status().isOk()); // older app: nothing happens
            assertEquals(1, ledger.findByRideTypeAndRideId("LOCAL", rideId).size());

            settings.update("localride.first_ride_free.enabled", "true", null, "test");
            postJson("/api/localride/estimate", cTok, trip).andExpect(jsonPath("$.firstRideText").doesNotExist())
                    .andExpect(jsonPath("$.options[0].fare.total").value(org.hamcrest.Matchers.greaterThan(0.0)));

            // With a limit: the customer pays the rest and the driver earns it
            settings.update("localride.first_ride_free.max_amount", "10", null, "test");
            String other = login(newUser("IT First Ride 2").phone());
            long second = book(other, "BIKE", lat, lng, lat + 0.02, lng + 0.02);
            ResultActions done = finish(second, dTok, other).andExpect(jsonPath("$.firstRideDiscount").value(10.0)).andExpect(jsonPath("$.paymentStatus").value("UNPAID"));
            BigDecimal pay = BigDecimal.valueOf(((Number) read(done, "$.finalFare")).doubleValue());
            assertTrue(pay.signum() > 0);
            postJson("/api/driver/localride/rides/" + second + "/cash-collected", dTok, null).andExpect(status().isOk());
            assertEquals(0, ledger.findByRideTypeAndRideId("LOCAL", second).stream().filter(e -> "RIDE_EARNING".equals(e.getEntryType()))
                    .findFirst().orElseThrow().getAmount().compareTo(pay));
        } finally {
            settings.update("localride.first_ride_free.enabled", "false", null, "test");
            settings.update("localride.first_ride_free.max_amount", "0", null, "test");
        }
    }

    /** Driver accepts the open offer, starts with the customer's OTP and completes. */
    private ResultActions finish(long rideId, String dTok, String cTok) throws Exception {
        Object offer = read(get("/api/driver/localride/offer", dTok).andExpect(status().isOk()), "$.offerId");
        postJson("/api/driver/localride/offers/" + offer + "/accept", dTok, null).andExpect(status().isOk());
        String otp = read(get("/api/localride/rides/" + rideId, cTok), "$.rideOtp");
        postJson("/api/driver/localride/rides/" + rideId + "/start", dTok, Map.of("otp", otp)).andExpect(status().isOk());
        return postJson("/api/driver/localride/rides/" + rideId + "/complete", dTok, null).andExpect(status().isOk());
    }

    @Test
    void cancellationFeeRules() throws Exception {
        // Zone: east (17.40, 78.62)
        double lat = 17.40, lng = 78.62;
        var customer = newUser("IT Customer cancel");
        String cTok = login(customer.phone());

        // 1. While searching: free
        var d1 = eligible("AUTO", lat + 0.001, lng);
        long r1 = book(cTok, "AUTO", lat, lng, lat + 0.03, lng);
        postJson("/api/localride/rides/" + r1 + "/cancel", cTok, Map.of("reason", "changed plan")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED_BY_CUSTOMER")).andExpect(jsonPath("$.cancellationFee").value(0));
        assertEquals("CANCELLED", offersOf(r1).get(0).getStatus());

        // 2. Soon after a driver accepted (inside the free time): free
        long r2 = book(cTok, "AUTO", lat, lng, lat + 0.03, lng);
        LocalRide accepted = service.acceptOffer(d1.id(), offersOf(r2).get(0).getId());
        assertEquals(LocalRide.ACCEPTED, accepted.getStatus());
        postJson("/api/localride/rides/" + r2 + "/cancel", cTok, Map.of("reason", "x")).andExpect(status().isOk())
                .andExpect(jsonPath("$.cancellationFee").value(0));

        // 3. Late cancellation (accepted 10 minutes ago): fee from the HYD AUTO fare (25)
        long r3 = book(cTok, "AUTO", lat, lng, lat + 0.03, lng);
        service.acceptOffer(d1.id(), offersOf(r3).get(0).getId());
        LocalRide late = rides.findById(r3).orElseThrow();
        late.setAcceptedAt(Instant.now().minus(Duration.ofMinutes(10)));
        rides.save(late);
        postJson("/api/localride/rides/" + r3 + "/cancel", cTok, Map.of("reason", "late")).andExpect(status().isOk())
                .andExpect(jsonPath("$.cancellationFee").value(25.0));

        // The fee shows in the next estimate and is collected on the next completed ride, then paid to the first driver
        ResultActions est = postJson("/api/localride/estimate", cTok, Map.of("pickupLat", lat, "pickupLng", lng, "dropLat", lat + 0.03, "dropLng", lng));
        List<Double> dues = read(est, "$.options[*].fare.previousDues");
        assertTrue(dues.stream().allMatch(x -> x == 25.0));

        var d2 = eligible("AUTO", lat - 0.001, lng);
        long r4 = book(cTok, "AUTO", lat, lng, lat + 0.03, lng);
        Long offered = offersOf(r4).get(0).getDriverUserId();
        service.acceptOffer(offered, offersOf(r4).get(0).getId());
        // 4. Driver cancels: penalty, and the ride searches again without that driver
        String offTok = login(offered.equals(d1.id()) ? d1.phone() : d2.phone());
        postJson("/api/driver/localride/rides/" + r4 + "/cancel", offTok, Map.of("reason", "vehicle problem")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SEARCHING"));
        assertTrue(ledger.findByRideTypeAndRideId("LOCAL", r4).stream()
                .anyMatch(e -> e.getEntryType().equals("DRIVER_CANCEL_PENALTY") && e.getDriverUserId().equals(offered)
                        && e.getAmount().compareTo(new BigDecimal("-20")) == 0));
        List<RideOffer> o4 = offersOf(r4);
        RideOffer second = o4.get(o4.size() - 1);
        assertNotEquals(offered, second.getDriverUserId());
        assertEquals("OFFERED", second.getStatus());

        LocalRide r = service.acceptOffer(second.getDriverUserId(), second.getId());
        r = service.arrived(second.getDriverUserId(), r4);
        r = service.start(second.getDriverUserId(), r4, rides.findById(r4).orElseThrow().getRideOtp());
        r = service.complete(second.getDriverUserId(), r4);
        assertEquals(0, r.getPreviousDues().compareTo(new BigDecimal("25")));
        assertTrue(rides.findById(r3).orElseThrow().isFeeSettled());
        assertTrue(ledger.findByRideTypeAndRideId("LOCAL", r3).stream()
                .anyMatch(e -> e.getEntryType().equals("CANCELLATION_COMPENSATION") && e.getDriverUserId().equals(d1.id())
                        && e.getAmount().compareTo(new BigDecimal("25")) == 0));
        // dues are not charged twice
        ResultActions est2 = postJson("/api/localride/estimate", cTok, Map.of("pickupLat", lat, "pickupLng", lng, "dropLat", lat + 0.03, "dropLng", lng));
        List<Double> dues2 = read(est2, "$.options[*].fare.previousDues");
        assertTrue(dues2.stream().allMatch(x -> x == 0.0));
    }

    @Test
    void adminFareUpdateIsAuditedAndCityScoped() throws Exception {
        String cityAdmin = login(TestAccounts.CITY_ADMIN_HYD);
        Long vja = city("VJA").getId();
        Long hyd = city("HYD").getId();
        Map<String, Object> body = new java.util.HashMap<>(Map.of("cityId", vja, "vehicleType", "BIKE", "baseFare", 20, "perKm", 6,
                "perMinute", 1, "minimumFare", 30, "reason", "test"));
        putJson("/api/admin/localride/fares", cityAdmin, body).andExpect(status().isForbidden());
        body.put("cityId", hyd);
        body.put("minimumFare", 30);
        putJson("/api/admin/localride/fares", cityAdmin, body).andExpect(status().isOk()).andExpect(jsonPath("$.minimumFare").value(30));
        List<Integer> cityIds = read(get("/api/admin/localride/fares", cityAdmin).andExpect(status().isOk()), "$[*].cityId");
        assertTrue(cityIds.stream().allMatch(id -> id.longValue() == hyd));
        get("/api/admin/localride/fares", login(TestAccounts.CUSTOMER_MALE)).andExpect(status().isForbidden());
    }

    @Test
    void serviceHoursCloseAVehicleTypeOutsideTheirTimes() throws Exception {
        String admin = login(TestAccounts.SUPER_ADMIN);
        String c = login(TestAccounts.CUSTOMER_MALE);
        Long hyd = city("HYD").getId();
        java.time.LocalTime now = java.time.LocalTime.now(com.ridebokking.driver.DriverService.IST);
        // a two-hour window that starts in three hours, so "now" is always outside it
        String start = now.plusHours(3).withSecond(0).withNano(0).toString(), end = now.plusHours(5).withSecond(0).withNano(0).toString();
        Map<String, Object> body = new java.util.HashMap<>(Map.of("cityId", hyd, "vehicleType", "CAB", "baseFare", 50, "perKm", 16,
                "perMinute", 2, "minimumFare", 100, "reason", "IT hours"));
        Map<String, Object> estimate = Map.of("pickupLat", 17.40, "pickupLng", 78.47, "dropLat", 17.43, "dropLng", 78.50);
        try {
            body.put("serviceStart", start);
            body.put("serviceEnd", start);
            putJson("/api/admin/localride/fares", admin, body).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_SERVICE_HOURS"));
            body.put("serviceEnd", end);
            putJson("/api/admin/localride/fares", admin, body).andExpect(status().isOk())
                    .andExpect(jsonPath("$.serviceStart").exists());
            ResultActions est = postJson("/api/localride/estimate", c, estimate).andExpect(status().isOk());
            assertEquals(List.of(false), read(est, "$.options[?(@.vehicleType=='CAB')].open"));
            assertEquals(List.of(0), read(est, "$.options[?(@.vehicleType=='CAB')].availableDrivers"));
            List<Boolean> bike = read(est, "$.options[?(@.vehicleType=='BIKE')].open");
            assertTrue(bike.stream().allMatch(Boolean.TRUE::equals));
            // guests see the same through the public estimate
            ResultActions pub = postJson("/api/public/localride/estimate", null, estimate).andExpect(status().isOk());
            assertEquals(List.of(false), read(pub, "$.options[?(@.vehicleType=='CAB')].open"));
            postJson("/api/localride/rides", c, Map.of("vehicleType", "CAB", "pickupLat", 17.40, "pickupLng", 78.47, "dropLat", 17.43, "dropLng", 78.50))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("OUTSIDE_SERVICE_HOURS"));
        } finally {
            body.put("serviceStart", null);
            body.put("serviceEnd", null);
            body.put("allDay", true);
            putJson("/api/admin/localride/fares", admin, body).andExpect(status().isOk());
        }
        ResultActions after = postJson("/api/localride/estimate", c, estimate).andExpect(status().isOk());
        assertEquals(List.of(true), read(after, "$.options[?(@.vehicleType=='CAB')].open"));
    }

    /** The app's LocalRide card shows only vehicle types with an active fare (Admin > Pricing). */
    @Test
    void publicCitiesListTheVehicleTypesWithAnActiveFare() throws Exception {
        String admin = login(TestAccounts.SUPER_ADMIN);
        String at = "$[?(@.code=='HYD')].localRideVehicles[*]";
        List<Map<String, Object>> rows = read(get("/api/admin/localride/fares", admin), "$[?(@.vehicleType=='AUTO')]");
        List<Integer> hyd = read(get("/api/public/cities", null), "$[?(@.code=='HYD')].id");
        Map<String, Object> auto = new java.util.HashMap<>(rows.stream().filter(r -> hyd.get(0).equals(r.get("cityId"))).findFirst().orElseThrow());
        assertEquals(List.of("BIKE", "AUTO", "CAB"), read(get("/api/public/cities", null), at));
        auto.put("reason", "vehicle list test");
        auto.put("active", false);
        try {
            putJson("/api/admin/localride/fares", admin, auto).andExpect(status().isOk());
            assertEquals(List.of("BIKE", "CAB"), read(get("/api/public/cities", null), at));
        } finally {
            auto.put("active", true);
            putJson("/api/admin/localride/fares", admin, auto).andExpect(status().isOk());
        }
    }
}
