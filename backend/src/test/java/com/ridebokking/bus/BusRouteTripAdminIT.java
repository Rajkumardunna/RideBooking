package com.ridebokking.bus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.bus.domain.BusRoute;
import com.ridebokking.bus.domain.BusTrip;
import com.ridebokking.testdata.TestAccounts;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Admin route overview, cross-trip resale list, operator route on/off and trip editing. */
class BusRouteTripAdminIT extends BusItSupport {

    @Test
    void adminRouteListIsRoleAndCityScoped() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN);
        List<Object> all = read(get("/api/admin/bus/routes", sa).andExpect(status().isOk()), "$[*].route.id");
        assertThat(all).isNotEmpty();
        get("/api/admin/bus/routes", sa).andExpect(jsonPath("$[0].stops").isArray()).andExpect(jsonPath("$[0].operatorName").isNotEmpty());

        // City Admin (Hyderabad) sees only routes touching Hyderabad
        Long hyd = cities.findByCodeIgnoreCase("HYD").orElseThrow().getId();
        String ca = login(TestAccounts.CITY_ADMIN_HYD);
        List<Number> from = read(get("/api/admin/bus/routes", ca).andExpect(status().isOk()), "$[*].route.fromCityId");
        List<Number> to = read(get("/api/admin/bus/routes", ca), "$[*].route.toCityId");
        for (int i = 0; i < from.size(); i++) {
            assertThat(from.get(i).longValue() == hyd || to.get(i).longValue() == hyd).isTrue();
        }

        // Support Admin and customers may not use it
        get("/api/admin/bus/routes", login(TestAccounts.SUPPORT_ADMIN)).andExpect(status().isForbidden());
        get("/api/admin/bus/routes", login(TestAccounts.CUSTOMER_MALE)).andExpect(status().isForbidden());
    }

    @Test
    void adminResaleListWorksWithoutTripId() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN);
        get("/api/admin/bus/resale", sa).andExpect(status().isOk()).andExpect(jsonPath("$").isArray());
        get("/api/admin/bus/resale?status=ACTIVE", sa).andExpect(status().isOk()).andExpect(jsonPath("$").isArray());
    }

    @Test
    void operatorEditsTripFareAndTimeOnlyWhileNoSeatIsTaken() throws Exception {
        String owner = login(TestAccounts.OPERATOR_OWNER);
        BusTrip t = newTrip(80);
        Instant newDep = Instant.now().plus(Duration.ofHours(90));

        putJson("/api/operator/trips/" + t.getId(), owner, Map.of("baseFare", 1200, "departureAt", newDep.toString(), "reason", "IT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.baseFare").value(1200.0));

        // another operator cannot touch it
        putJson("/api/operator/trips/" + t.getId(), login(TestAccounts.OPERATOR2_OWNER), Map.of("baseFare", 1))
                .andExpect(status().isNotFound());
        // boarding staff cannot edit trips
        putJson("/api/operator/trips/" + t.getId(), login(TestAccounts.OPERATOR_BOARDING), Map.of("baseFare", 900))
                .andExpect(status().isForbidden());

        // once a seat is booked, the time cannot move, but the fare for new bookings can change
        String cust = login(TestAccounts.CUSTOMER_MALE);
        bookAndPay(cust, t.getId(), pax("U5", "Ravi", 30, "MALE"));
        putJson("/api/operator/trips/" + t.getId(), owner, Map.of("departureAt", newDep.plus(Duration.ofHours(2)).toString()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TRIP_HAS_BOOKINGS"));
        putJson("/api/operator/trips/" + t.getId(), owner, Map.of("baseFare", 1300)).andExpect(status().isOk());
    }

    @Test
    void tripWithoutRouteOrBusIsAClearError() throws Exception {
        String owner = login(TestAccounts.OPERATOR_OWNER);
        postJson("/api/operator/trips", owner, Map.of("routeId", hydVja().getId(), "departureAt", "2035-01-01T05:00:00Z", "baseFare", 500))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        postJson("/api/operator/trips", owner, Map.of("busId", 1, "departureAt", "2035-01-01T05:00:00Z", "baseFare", 500))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void settingsThatWouldStopBookingsAreRefused() throws Exception {
        String su = login(TestAccounts.SUPER_ADMIN);
        for (String[] kv : new String[][] {{"bus.max_seats_per_booking", "0"}, {"bus.seat_lock.minutes", "0"}, {"localride.start_otp.max_attempts", "0"}}) {
            putJson("/api/admin/settings/" + kv[0], su, Map.of("value", kv[1], "reason", "IT")).andExpect(status().isBadRequest());
        }
    }

    @Test
    void routeTurnedOffBlocksNewTripsButKeepsScheduledOnes() throws Exception {
        String owner = login(TestAccounts.OPERATOR_OWNER);
        BusTrip existing = newTrip(100);
        BusRoute route = hydVja();
        try {
            putJson("/api/operator/routes/" + route.getId() + "/active", owner, Map.of("active", false, "reason", "IT"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
            postJson("/api/operator/trips", owner, Map.of("routeId", route.getId(), "busId", existing.getBusId(),
                    "departureAt", Instant.now().plus(Duration.ofHours(200)).toString(), "baseFare", new BigDecimal("900")))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ROUTE_INACTIVE"));
            // the trip that was already scheduled is untouched
            get("/api/bus/trips/" + existing.getId() + "/seats", login(TestAccounts.CUSTOMER_MALE)).andExpect(status().isOk());
        } finally {
            putJson("/api/operator/routes/" + route.getId() + "/active", owner, Map.of("active", true, "reason", "IT restore"))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void unpublishedTripsAreHiddenFromCustomersButKeepTheirBookings() throws Exception {
        String owner = login(TestAccounts.OPERATOR_OWNER);
        String cust = login(TestAccounts.CUSTOMER_MALE);
        BusTrip t = newTrip(130);
        String day = t.getDepartureAt().atZone(com.ridebokking.bus.service.PricingService.IST).toLocalDate().toString();
        Map<String, Object> search = Map.of("fromCityId", t.getFromCityId(), "toCityId", t.getToCityId(), "date", day);
        long bookingId = bookAndPay(cust, t.getId(), pax("U6", "Ravi", 30, "MALE"));

        // only the owning operator's managers may publish or unpublish
        postJson("/api/operator/trips/" + t.getId() + "/publish", login(TestAccounts.OPERATOR2_OWNER), Map.of("published", false))
                .andExpect(status().isNotFound());
        postJson("/api/operator/trips/" + t.getId() + "/publish", login(TestAccounts.OPERATOR_BOARDING), Map.of("published", false))
                .andExpect(status().isForbidden());
        postJson("/api/operator/trips/" + t.getId() + "/publish", cust, Map.of("published", false)).andExpect(status().isForbidden());
        postJson("/api/operator/trips/" + t.getId() + "/publish", owner, Map.of()).andExpect(status().isBadRequest());

        postJson("/api/operator/trips/" + t.getId() + "/publish", owner, Map.of("published", false, "reason", "IT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.published").value(false));
        List<Object> found = read(postJson("/api/public/bus/search", null, search).andExpect(status().isOk()), "$[?(@.tripId==" + t.getId() + ")]");
        assertThat(found).isEmpty();
        get("/api/public/bus/trips/" + t.getId(), null).andExpect(status().isNotFound());
        lock(cust, t.getId(), "U7").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TRIP_NOT_BOOKABLE"));
        // the operator still sees it, and the earlier booking is untouched
        List<Object> mine = read(get("/api/operator/trips", owner).andExpect(status().isOk()), "$[?(@.id==" + t.getId() + ")].published");
        assertThat(mine).containsExactly(false);
        booking(cust, bookingId).andExpect(jsonPath("$.status").value("CONFIRMED"));

        postJson("/api/operator/trips/" + t.getId() + "/publish", owner, Map.of("published", true, "reason", "IT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.published").value(true));
        found = read(postJson("/api/public/bus/search", null, search).andExpect(status().isOk()), "$[?(@.tripId==" + t.getId() + ")]");
        assertThat(found).hasSize(1);
    }

    @Test
    void cityAdminCancelsOnlyTripsOfTheirCitiesAndCancelledTripShowsNoFreeSeats() throws Exception {
        String owner = login(TestAccounts.OPERATOR_OWNER);
        Long blr = cities.findByCodeIgnoreCase("BLR").orElseThrow().getId();
        Long maa = cities.findByCodeIgnoreCase("MAA").orElseThrow().getId();
        String tag = java.util.UUID.randomUUID().toString().substring(0, 6);
        Number routeId = read(postJson("/api/operator/routes", owner, Map.of("fromCityId", blr, "toCityId", maa, "distanceKm", 350, "durationMinutes", 360,
                "stops", List.of(
                        Map.of("cityId", blr, "name", "IT Majestic " + tag, "address", "Majestic", "latitude", 12.9767, "longitude", 77.5713,
                                "stopType", "BOARDING", "minutesFromStart", 0),
                        Map.of("cityId", maa, "name", "IT CMBT " + tag, "address", "CMBT", "latitude", 13.0694, "longitude", 80.1948,
                                "stopType", "DROPPING", "minutesFromStart", 360))))
                .andExpect(status().isOk()), "$.route.id");
        BusTrip hydTrip = newTrip(70);
        BusTrip other = inventory.createTripInternal(op1(), routeId.longValue(), hydTrip.getBusId(), Instant.now().plus(Duration.ofHours(120)),
                new BigDecimal("900"), null);

        String ca = login(TestAccounts.CITY_ADMIN_HYD);
        // City Admin sees bookings of their city only (list and detail)
        String cust = login(TestAccounts.CUSTOMER_MALE);
        long hydBooking = bookAndPay(cust, hydTrip.getId(), pax("U7", "Ravi", 30, "MALE"));
        long otherBooking = bookAndPay(cust, other.getId(), pax("U7", "Ravi", 30, "MALE"));
        List<Number> seen = read(get("/api/admin/bus/bookings", ca).andExpect(status().isOk()), "$.content[*].id");
        assertThat(seen.stream().map(Number::longValue).toList()).contains(hydBooking).doesNotContain(otherBooking);
        get("/api/admin/bus/bookings/" + otherBooking, ca).andExpect(status().isForbidden());
        get("/api/admin/bus/bookings/" + hydBooking, ca).andExpect(status().isOk());
        List<Number> all = read(get("/api/admin/bus/bookings", login(TestAccounts.SUPER_ADMIN)), "$.content[*].id");
        assertThat(all.stream().map(Number::longValue).toList()).contains(hydBooking, otherBooking);

        postJson("/api/admin/bus/trips/" + other.getId() + "/cancel", ca, Map.of("reason", "IT not my city"))
                .andExpect(status().isForbidden());
        postJson("/api/admin/bus/trips/" + hydTrip.getId() + "/cancel", ca, Map.of("reason", "IT road closed"))
                .andExpect(status().isOk());
        // Super Admin may cancel any city's trip
        postJson("/api/admin/bus/trips/" + other.getId() + "/cancel", login(TestAccounts.SUPER_ADMIN), Map.of("reason", "IT"))
                .andExpect(status().isOk());

        List<String> statuses = read(get("/api/public/bus/trips/" + hydTrip.getId() + "/seats", null).andExpect(status().isOk()), "$[*].status");
        assertThat(statuses).isNotEmpty().allMatch("BLOCKED"::equals);
    }
}
