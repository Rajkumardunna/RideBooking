package com.ridebokking.friendlyride;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.common.ApiException;
import com.ridebokking.driver.DriverService;
import com.ridebokking.friendlyride.FriendlyRideRepositories.FrSeatRequestRepository;
import com.ridebokking.friendlyride.FriendlyRideRepositories.FrTripRepository;
import com.ridebokking.ride.RideITBase;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

class FriendlyRideIT extends RideITBase {

    @Autowired FriendlyRideService service;
    @Autowired FrTripRepository trips;
    @Autowired FrSeatRequestRepository requests;

    private Instant departure(int days) { return Instant.now().plus(Duration.ofDays(days)).truncatedTo(ChronoUnit.MINUTES); }

    private long createTrip(String dTok, Long vehicleId, Instant dep, int seats, int price) throws Exception {
        ResultActions r = postJson("/api/driver/friendlyride/trips", dTok, Map.of("vehicleId", vehicleId, "fromCityId", city("HYD").getId(),
                "toCityId", city("VJA").getId(), "fromText", "Ameerpet", "toText", "Benz Circle", "departureAt", dep.toString(),
                "seats", seats, "seatPrice", price)).andExpect(status().isOk());
        return readLong(r, "$.id");
    }

    @Test
    void tripCreationRulesAndSearch() throws Exception {
        var driver = newDriver("CAR", "HYD", 17.40, 78.47, false, false, true);
        String dTok = login(driver.phone());
        Instant dep = departure(2);
        // Above the cost-sharing cap (distance x max price per km)
        postJson("/api/driver/friendlyride/trips", dTok, Map.of("vehicleId", driver.vehicleId(), "fromCityId", city("HYD").getId(),
                "toCityId", city("VJA").getId(), "departureAt", dep.toString(), "seats", 2, "seatPrice", 5000))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRICE_ABOVE_COST_SHARE"));
        // More seats than the car has (4 seats incl. driver -> 3)
        postJson("/api/driver/friendlyride/trips", dTok, Map.of("vehicleId", driver.vehicleId(), "fromCityId", city("HYD").getId(),
                "toCityId", city("VJA").getId(), "departureAt", dep.toString(), "seats", 4, "seatPrice", 400))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_SEATS"));
        // Vehicle not approved
        var unapproved = newDriver("CAR", "HYD", 17.40, 78.47, false, false, false);
        postJson("/api/driver/friendlyride/trips", login(unapproved.phone()), Map.of("vehicleId", unapproved.vehicleId(), "fromCityId", city("HYD").getId(),
                "toCityId", city("VJA").getId(), "departureAt", dep.toString(), "seats", 2, "seatPrice", 400))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VEHICLE_NOT_APPROVED"));

        long tripId = createTrip(dTok, driver.vehicleId(), dep, 3, 400);
        var passenger = newUser("IT Passenger search");
        String date = dep.atZone(DriverService.IST).toLocalDate().toString();
        ResultActions s = get("/api/friendlyride/search?fromCityId=" + city("HYD").getId() + "&toCityId=" + city("VJA").getId()
                + "&date=" + date + "&seats=2", login(passenger.phone())).andExpect(status().isOk());
        List<Integer> ids = read(s, "$[*].trip.id");
        assertTrue(ids.stream().anyMatch(i -> i.longValue() == tripId));
        String body = s.andReturn().getResponse().getContentAsString();
        assertFalse(body.contains(driver.phone()), "search results never show the driver's phone");
        // The driver does not see their own trip in search
        List<Integer> own = read(get("/api/friendlyride/search?fromCityId=" + city("HYD").getId() + "&toCityId=" + city("VJA").getId()
                + "&date=" + date, dTok), "$[*].trip.id");
        assertTrue(own.stream().noneMatch(i -> i.longValue() == tripId));
    }

    @Test
    void negotiationOfferCounterAcceptAndHistory() throws Exception {
        var driver = newDriver("CAR", "HYD", 17.40, 78.47, false, false, true);
        String dTok = login(driver.phone());
        long tripId = createTrip(dTok, driver.vehicleId(), departure(3), 3, 400);
        var passenger = newUser("IT Passenger nego");
        String pTok = login(passenger.phone());

        long reqId = readLong(postJson("/api/friendlyride/trips/" + tripId + "/requests", pTok, Map.of("seats", 2, "pricePerSeat", 300))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING")), "$.id");
        // duplicate request refused
        postJson("/api/friendlyride/trips/" + tripId + "/requests", pTok, Map.of("seats", 1)).andExpect(status().isConflict());
        // passenger cannot accept their own offer
        postJson("/api/friendlyride/requests/" + reqId + "/accept", pTok, null).andExpect(status().isConflict());

        postJson("/api/driver/friendlyride/requests/" + reqId + "/counter", dTok, Map.of("pricePerSeat", 350))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COUNTERED"));
        postJson("/api/friendlyride/requests/" + reqId + "/counter", pTok, Map.of("pricePerSeat", 320))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        // a counter above the cost-sharing cap is refused
        postJson("/api/driver/friendlyride/requests/" + reqId + "/counter", dTok, Map.of("pricePerSeat", 99999))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRICE_ABOVE_COST_SHARE"));
        postJson("/api/driver/friendlyride/requests/" + reqId + "/accept", dTok, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED")).andExpect(jsonPath("$.agreedPricePerSeat").value(320.0));

        FrTrip t = trips.findById(tripId).orElseThrow();
        assertEquals(1, t.getAvailableSeats());
        List<String> actions = read(get("/api/friendlyride/requests/" + reqId + "/history", pTok).andExpect(status().isOk()), "$[*].action");
        assertEquals(List.of("OFFER", "COUNTER", "COUNTER", "ACCEPT"), actions);
        // the driver can read the history too; a stranger cannot
        get("/api/friendlyride/requests/" + reqId + "/history", dTok).andExpect(status().isOk());
        get("/api/friendlyride/requests/" + reqId + "/history", login(newUser("IT stranger").phone())).andExpect(status().isNotFound());

        // Rating only after the trip is completed
        postJson("/api/rides/ratings", pTok, Map.of("rideType", "FRIENDLY", "rideId", tripId, "rating", 5))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("RIDE_NOT_COMPLETED"));
        // Passenger cancels the accepted booking: seats come back
        postJson("/api/friendlyride/requests/" + reqId + "/cancel", pTok, null).andExpect(status().isOk());
        assertEquals(3, trips.findById(tripId).orElseThrow().getAvailableSeats());
    }

    @Test
    void offersExpireAndCannotBeAcceptedAfterwards() throws Exception {
        var driver = newDriver("CAR", "HYD", 17.40, 78.47, false, false, true);
        String dTok = login(driver.phone());
        long tripId = createTrip(dTok, driver.vehicleId(), departure(4), 3, 400);
        var passenger = newUser("IT Passenger expiry");
        long reqId = readLong(postJson("/api/friendlyride/trips/" + tripId + "/requests", login(passenger.phone()), Map.of("seats", 1, "pricePerSeat", 350))
                .andExpect(status().isOk()), "$.id");
        assertTrue(service.expireOffers(Instant.now().plus(Duration.ofMinutes(31))) >= 1);
        assertEquals("EXPIRED", requests.findById(reqId).orElseThrow().getStatus());
        postJson("/api/driver/friendlyride/requests/" + reqId + "/accept", dTok, null).andExpect(status().isConflict());
        assertEquals(3, trips.findById(tripId).orElseThrow().getAvailableSeats());
        List<String> actions = read(get("/api/friendlyride/requests/" + reqId + "/history", dTok), "$[*].action");
        assertEquals("EXPIRE", actions.get(actions.size() - 1));
    }

    @Test
    void seatsNeverGoNegativeUnderConcurrentAccepts() throws Exception {
        var driver = newDriver("CAR", "HYD", 17.40, 78.47, false, false, true);
        long tripId = createTrip(login(driver.phone()), driver.vehicleId(), departure(5), 3, 400);
        List<Long> reqIds = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            var p = newUser("IT Passenger conc " + i);
            reqIds.add(service.requestSeats(p.id(), tripId, 1, new BigDecimal("380")).getId());
        }
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger ok = new AtomicInteger();
        AtomicInteger refused = new AtomicInteger();
        List<Future<?>> fs = new ArrayList<>();
        for (Long id : reqIds) {
            fs.add(pool.submit(() -> {
                go.await();
                try {
                    service.driverAccept(driver.id(), id);
                    ok.incrementAndGet();
                } catch (ApiException e) {
                    refused.incrementAndGet();
                }
                return null;
            }));
        }
        go.countDown();
        for (Future<?> f : fs) f.get(60, TimeUnit.SECONDS);
        pool.shutdown();
        FrTrip t = trips.findById(tripId).orElseThrow();
        assertEquals(3, ok.get(), "exactly the 3 available seats are given");
        assertEquals(5, refused.get());
        assertEquals(0, t.getAvailableSeats());
        assertEquals("FULL", t.getStatus());
        long accepted = requests.findByTripIdOrderByCreatedAtAsc(tripId).stream().filter(r -> r.getStatus().equals("ACCEPTED")).count();
        assertEquals(3, accepted);
    }

    @Test
    void completedTripCanBeRatedByPassenger() throws Exception {
        var driver = newDriver("CAR", "HYD", 17.40, 78.47, false, false, true);
        String dTok = login(driver.phone());
        long tripId = createTrip(dTok, driver.vehicleId(), departure(1), 2, 300);
        var passenger = newUser("IT Passenger rate");
        String pTok = login(passenger.phone());
        long reqId = readLong(postJson("/api/friendlyride/trips/" + tripId + "/requests", pTok, Map.of("seats", 1)).andExpect(status().isOk()), "$.id");
        postJson("/api/driver/friendlyride/requests/" + reqId + "/accept", dTok, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.agreedPricePerSeat").value(300.0));
        postJson("/api/driver/friendlyride/trips/" + tripId + "/start", dTok, null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("STARTED"));
        postJson("/api/driver/friendlyride/trips/" + tripId + "/complete", dTok, null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
        postJson("/api/rides/ratings", pTok, Map.of("rideType", "FRIENDLY", "rideId", tripId, "rating", 4)).andExpect(status().isOk());
        postJson("/api/rides/ratings", dTok, Map.of("rideType", "FRIENDLY", "rideId", tripId, "toUserId", passenger.id(), "rating", 5)).andExpect(status().isOk());
        assertEquals(1, profiles.findById(driver.id()).orElseThrow().getRatingCount());
    }
}
