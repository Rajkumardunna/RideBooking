package com.ridebokking.bus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.bus.domain.BusTrip;
import com.ridebokking.bus.domain.TripSeat;
import com.ridebokking.bus.repo.BusRepositories.TripSeatRepository;
import com.ridebokking.testdata.TestAccounts;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import net.minidev.json.JSONArray;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Operators that also sell on their own website: seat quota, seats sold outside, and the Partner API. */
class PartnerApiIT extends BusItSupport {

    @Autowired TripSeatRepository tripSeats;

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder rget(String url) {
        return org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url);
    }

    private String seatStatus(Long tripId, String seat) {
        return tripSeats.findByTripIdOrderByDeckAscRowNoAscColNoAsc(tripId).stream().filter(s -> s.getSeatNumber().equals(seat))
                .findFirst().map(s -> s.getStatus() + (s.getBlockedBy() == null ? "" : ":" + s.getBlockedBy())).orElseThrow();
    }

    private ResultActions partner(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder b, String key, Object body) throws Exception {
        if (key != null) b.header("X-Api-Key", key);
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(json(body));
        return mvc.perform(b);
    }

    @Test
    void seatQuotaKeepsTheOtherSeatsForTheOperator() throws Exception {
        String owner = login(TestAccounts.OPERATOR_OWNER);
        BusTrip before = newTrip(200);
        // Only L3-L6 are sold on RideBooking; apply it to the bus's trip that already exists
        putJson("/api/operator/buses/" + before.getBusId() + "/app-seats", owner, Map.of("appSeats", List.of("L3", "L4", "L5", "L6"), "applyToTrips", true))
                .andExpect(status().isOk()).andExpect(jsonPath("$.tripsUpdated").value(1)).andExpect(jsonPath("$.seatsTotal").value(30));
        assertThat(seatStatus(before.getId(), "L3")).isEqualTo("AVAILABLE");
        assertThat(seatStatus(before.getId(), "L7")).isEqualTo("BLOCKED:QUOTA");
        // A new trip of that bus starts with the same quota
        BusTrip next = inventory.createTripInternal(op1(), before.getRouteId(), before.getBusId(), Instant.now().plus(Duration.ofHours(230)),
                before.getBaseFare(), null);
        assertThat(seatStatus(next.getId(), "L4")).isEqualTo("AVAILABLE");
        assertThat(seatStatus(next.getId(), "U1")).isEqualTo("BLOCKED:QUOTA");
        String customer = login(TestAccounts.CUSTOMER_MALE);
        lock(customer, next.getId(), "U1").andExpect(status().isConflict());
        // Unknown seat is refused; every seat again = no quota, and the kept seats come back
        putJson("/api/operator/buses/" + before.getBusId() + "/app-seats", owner, Map.of("appSeats", List.of("Z9"))).andExpect(status().isBadRequest());
        java.util.HashMap<String, Object> all = new java.util.HashMap<>();
        all.put("appSeats", null);
        all.put("applyToTrips", true);
        putJson("/api/operator/buses/" + before.getBusId() + "/app-seats", owner, all).andExpect(status().isOk()).andExpect(jsonPath("$.tripsUpdated").value(2));
        assertThat(seatStatus(next.getId(), "U1")).isEqualTo("AVAILABLE");
    }

    @Test
    void seatSoldOnTheOperatorsWebsiteIsNeverSoldAgain() throws Exception {
        String owner = login(TestAccounts.OPERATOR_OWNER);
        String customer = login(TestAccounts.CUSTOMER_MALE);
        BusTrip trip = newTrip(210);
        // Portal: mark L9 sold at the counter
        postJson("/api/operator/trips/" + trip.getId() + "/seats/hold", owner, Map.of("seats", List.of("L9"), "reason", "OUTSIDE", "ref", "RAJ-1001"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SOLD_OUTSIDE"));
        get("/api/operator/trips/" + trip.getId() + "/seats", owner).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.seatNumber=='L9')].status").value("SOLD_OUTSIDE"))
                .andExpect(jsonPath("$[?(@.seatNumber=='L9')].outsideRef").value("RAJ-1001"));
        lock(customer, trip.getId(), "L9").andExpect(status().isConflict());
        // A RideBooking ticket can never be blocked or released by the operator
        bookAndPay(customer, trip.getId(), pax("L10", "Ravi", 35, "MALE"));
        postJson("/api/operator/trips/" + trip.getId() + "/seats/hold", owner, Map.of("seats", List.of("L10", "L11")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SEAT_NOT_FREE"));
        assertThat(seatStatus(trip.getId(), "L11")).isEqualTo("AVAILABLE"); // all or nothing
        postJson("/api/operator/trips/" + trip.getId() + "/seats/release", owner, Map.of("seats", List.of("L10")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SEAT_NOT_HELD"));
        // Outside sale cancelled: the seat is on RideBooking again
        postJson("/api/operator/trips/" + trip.getId() + "/seats/release", owner, Map.of("seats", List.of("L9"))).andExpect(status().isOk());
        lock(customer, trip.getId(), "L9").andExpect(status().isOk());
        // Another operator never sees this trip's seats
        get("/api/operator/trips/" + trip.getId() + "/seats", login(TestAccounts.OPERATOR2_OWNER)).andExpect(status().isNotFound());
    }

    @Test
    void operatorWebsiteSyncsThroughThePartnerApi() throws Exception {
        String owner = login(TestAccounts.OPERATOR_OWNER);
        BusTrip trip = newTrip(220);
        // No key / wrong key
        partner(rget("/api/partner/v1/trips"), null, null).andExpect(status().isUnauthorized());
        partner(rget("/api/partner/v1/trips"), "rbp_wrong", null).andExpect(status().isUnauthorized());
        // Only the owner makes keys; the key is shown once and only its start is listed
        postJson("/api/operator/api-keys", login(TestAccounts.OPERATOR_BOARDING), Map.of("name", "x")).andExpect(status().isForbidden());
        ResultActions made = postJson("/api/operator/api-keys", owner, Map.of("name", "Raj Travels website")).andExpect(status().isOk());
        String key = read(made, "$.apiKey");
        long keyId = readLong(made, "$.key.id");
        assertThat(key).startsWith("rbp_");
        get("/api/operator/api-keys", owner).andExpect(status().isOk()).andExpect(jsonPath("$[0].keyHash").doesNotExist())
                .andExpect(jsonPath("$[0].keyPrefix").value(key.substring(0, 10)));

        String day = trip.getDepartureAt().atZone(com.ridebokking.bus.service.PricingService.IST).toLocalDate().toString();
        JSONArray mine = read(partner(rget("/api/partner/v1/trips?from=" + day + "&to=" + day), key, null).andExpect(status().isOk()),
                "$[?(@.tripId==" + trip.getId() + ")].seatsTotal");
        assertThat(mine).containsExactly(30);
        partner(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/partner/v1/trips/" + trip.getId() + "/external-ref"), key,
                Map.of("externalRef", "RAJ-TRIP-77")).andExpect(status().isOk()).andExpect(jsonPath("$.externalRef").value("RAJ-TRIP-77"));
        // Their website sells U3: we stop selling it
        partner(post("/api/partner/v1/trips/" + trip.getId() + "/hold"), key, Map.of("seats", List.of("U3"), "ref", "W-55"))
                .andExpect(status().isOk());
        assertThat(seatStatus(trip.getId(), "U3")).isEqualTo("BLOCKED:" + TripSeat.BY_OUTSIDE);
        partner(rget("/api/partner/v1/trips/" + trip.getId() + "/seats"), key, null).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.seatNumber=='U3')].status").value("SOLD_OUTSIDE"));
        // A customer books U4 on RideBooking: their website reads it from the ticket feed and blocks it on its side
        Instant since = Instant.now().minusSeconds(5);
        String customer = login(TestAccounts.CUSTOMER_MALE);
        bookAndPay(customer, trip.getId(), pax("U4", "Ravi", 35, "MALE"));
        ResultActions feed = partner(rget("/api/partner/v1/tickets?since=" + since), key, null).andExpect(status().isOk());
        JSONArray seats = read(feed, "$.tickets[?(@.tripId==" + trip.getId() + ")].seatNumber");
        assertThat(seats).containsExactly("U4");
        JSONArray refs = read(feed, "$.tickets[?(@.tripId==" + trip.getId() + ")].tripExternalRef");
        assertThat(refs).containsExactly("RAJ-TRIP-77");
        // Their website cannot take a seat sold here
        partner(post("/api/partner/v1/trips/" + trip.getId() + "/hold"), key, Map.of("seats", List.of("U4")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SEAT_NOT_FREE"));
        // Another operator's key cannot touch this trip
        String other = read(postJson("/api/operator/api-keys", login(TestAccounts.OPERATOR2_OWNER), Map.of("name", "Other")).andExpect(status().isOk()), "$.apiKey");
        partner(post("/api/partner/v1/trips/" + trip.getId() + "/release"), other, Map.of("seats", List.of("U3"))).andExpect(status().isNotFound());
        partner(post("/api/partner/v1/trips/" + trip.getId() + "/release"), key, Map.of("seats", List.of("U3"))).andExpect(status().isOk());
        // Revoked key stops working at once
        deleteJson("/api/operator/api-keys/" + keyId, owner, null).andExpect(status().isOk());
        partner(rget("/api/partner/v1/trips"), key, null).andExpect(status().isUnauthorized());
    }

    @Test
    void routeCanStartAtAnyVillage() throws Exception {
        String owner = login(TestAccounts.OPERATOR_OWNER);
        Map<String, Object> place = new java.util.HashMap<>(Map.of("name", "Itplacevillage", "state", "Andhra Pradesh", "district", "Krishna",
                "subDistrict", "Nandigama", "village", "Itplacevillage"));
        postJson("/api/operator/places", owner, place).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("LOCATION_REQUIRED"));
        place.put("latitude", 16.7716);
        place.put("longitude", 80.2864);
        long id = readLong(postJson("/api/operator/places", owner, place).andExpect(status().isOk())
                .andExpect(jsonPath("$.busEnabled").value(true)).andExpect(jsonPath("$.friendlyRideEnabled").value(false)), "$.id");
        // The same place again is reused, not added twice; it is now in the city lists
        assertThat(readLong(postJson("/api/operator/places", owner, place).andExpect(status().isOk()), "$.id")).isEqualTo(id);
        get("/api/public/cities?q=Itplacevillage", null).andExpect(jsonPath("$.length()").value(1));
        // Existing cities are reused by name
        Long hyd = cities.findByCodeIgnoreCase("HYD").orElseThrow().getId();
        assertThat(readLong(postJson("/api/operator/places", owner, Map.of("name", "Hyderabad", "state", "Telangana")).andExpect(status().isOk()), "$.id")).isEqualTo(hyd);
        postJson("/api/operator/places", login(TestAccounts.OPERATOR_BOARDING), place).andExpect(status().isForbidden());
    }
}
