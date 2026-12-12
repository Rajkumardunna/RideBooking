package com.ridebokking.bus;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.bus.domain.BusRoute;
import com.ridebokking.bus.domain.BusTrip;
import com.ridebokking.bus.repo.BusRepositories.StaffRepository;
import com.ridebokking.bus.service.InventoryService;
import com.ridebokking.geo.GeoRepositories.CityRepository;
import com.ridebokking.testdata.TestAccounts;
import com.ridebokking.user.UserRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** Helpers for BookTheBus integration tests. Every test makes its own bus and trip, so tests do not affect each other. */
abstract class BusItSupport extends IntegrationTestBase {

    @Autowired protected InventoryService inventory;
    @Autowired protected StaffRepository staff;
    @Autowired protected UserRepository users;
    @Autowired protected CityRepository cities;

    protected Long userId(String phone) { return users.findByPhone(phone).orElseThrow().getId(); }

    protected Long op1() { return staff.findByUserIdAndActiveTrue(userId(TestAccounts.OPERATOR_OWNER)).get(0).getOperatorId(); }

    protected Long op2() { return staff.findByUserIdAndActiveTrue(userId(TestAccounts.OPERATOR2_OWNER)).get(0).getOperatorId(); }

    /** Operator 1's Hyderabad → Vijayawada route (seed data). */
    protected BusRoute hydVja() {
        Long hyd = cities.findByCodeIgnoreCase("HYD").orElseThrow().getId();
        Long vja = cities.findByCodeIgnoreCase("VJA").orElseThrow().getId();
        return inventory.routes(op1()).stream().map(InventoryService.RouteView::route)
                .filter(r -> r.getFromCityId().equals(hyd) && r.getToCityId().equals(vja)).findFirst().orElseThrow();
    }

    /** A new sleeper bus of operator 1 (30 berths: L1-L15, U1-U15; L1, L2 ladies only) with one trip. */
    protected BusTrip newTrip(long hoursAhead) {
        Long op = op1();
        Long layout = inventory.layouts(op).stream().filter(l -> l.seats().size() == 30).findFirst().orElseThrow().layout().getId();
        String reg = "TSIT" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        Long bus = inventory.saveBus(op, null, new InventoryService.BusRequest(reg, "IT Sleeper " + reg, true, "SLEEPER", layout,
                List.of("AC", "WATER"), true, true), null).getId();
        return inventory.createTripInternal(op, hydVja().getId(), bus, Instant.now().plus(Duration.ofHours(hoursAhead)), new BigDecimal("1000"), null);
    }

    protected static Map<String, Object> pax(String seat, String name, int age, String gender) {
        return Map.of("seatNumber", seat, "name", name, "age", age, "gender", gender);
    }

    protected ResultActions lock(String token, Long tripId, String... seats) throws Exception {
        return postJson("/api/bus/trips/" + tripId + "/lock", token, Map.of("seats", List.of(seats)));
    }

    /** Locks the seats and creates the booking. Returns the booking id. */
    @SafeVarargs
    protected final long book(String token, Long tripId, Map<String, Object>... passengers) throws Exception {
        List<String> seats = new ArrayList<>();
        for (Map<String, Object> p : passengers) seats.add((String) p.get("seatNumber"));
        lock(token, tripId, seats.toArray(String[]::new)).andExpect(status().isOk());
        ResultActions r = postJson("/api/bus/bookings", token, Map.of("tripId", tripId, "passengers", List.of(passengers)))
                .andExpect(status().isOk());
        return readLong(r, "$.id");
    }

    /** Starts payment (UPI, sandbox). Returns the payment reference. */
    protected String pay(String token, long bookingId) throws Exception {
        ResultActions r = call(post("/api/bus/bookings/" + bookingId + "/pay").header("Idempotency-Key", UUID.randomUUID().toString()),
                token, Map.of("method", "UPI")).andExpect(status().isOk());
        return read(r, "$.paymentRef");
    }

    protected ResultActions sandbox(String token, String paymentRef, boolean success) throws Exception {
        return postJson("/api/payments/" + paymentRef + "/sandbox/complete", token, Map.of("success", success));
    }

    @SafeVarargs
    protected final long bookAndPay(String token, Long tripId, Map<String, Object>... passengers) throws Exception {
        long id = book(token, tripId, passengers);
        sandbox(token, pay(token, id), true).andExpect(status().isOk());
        return id;
    }

    protected ResultActions booking(String token, long id) throws Exception {
        return get("/api/bus/bookings/" + id, token).andExpect(status().isOk());
    }

    protected ResultActions scan(String staffToken, Long tripId, String qrToken) throws Exception {
        return postJson("/api/operator/boarding/scan", staffToken, Map.of("tripId", tripId, "qr", "RBT:" + qrToken)).andExpect(status().isOk());
    }

    protected static BigDecimal dec(Object o) { return new BigDecimal(o.toString()); }
}
