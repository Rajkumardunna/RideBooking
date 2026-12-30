package com.ridebokking.driver;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.ride.RideITBase;
import com.ridebokking.testdata.TestAccounts;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Launch offer for drivers, the spots counter, and the "Customer booking" switch. */
class LaunchDriverOfferIT extends RideITBase {

    @Autowired SubscriptionService subscriptions;
    @Autowired SettingsService settings;
    @Autowired JdbcTemplate jdbc;

    private void set(String key, Object value) { settings.update(key, String.valueOf(value), null, "test"); }

    private int taken() { return jdbc.queryForObject("select count(*) from launch_offer_grants where kind = 'DRIVER'", Integer.class); }

    @AfterEach
    void reset() {
        set("launch.driver.slots", 999);
        set("launch.counts.rejected_enabled", true);
        set("launch.driver.enabled", true);
        set("customer.booking.enabled", true);
    }

    private TestDriver fresh() {
        TestDriver d = newDriver("AUTO", "HYD", 17.45, 78.40, false, false, true);
        DriverProfile p = profiles.findById(d.id()).orElseThrow();
        p.setTrialUsed(false);
        profiles.save(p);
        return d;
    }

    @Test
    void driverGetsTheMonthsOfTheVehicleTypeOnceWhenDriverAndVehicleAreApproved() throws Exception {
        TestDriver d = fresh();
        subscriptions.startFreePeriod(d.id(), "AUTO", false, true);
        assertTrue(subscriptions.active(d.id()).isEmpty(), "waits for the driver approval, and no trial starts meanwhile");
        int before = taken();
        subscriptions.startFreePeriod(d.id(), "AUTO", true, true);
        subscriptions.startFreePeriod(d.id(), "AUTO", true, true); // approved again: no second offer, no trial on top
        List<DriverSubscription> all = subscriptions.history(d.id());
        assertEquals(1, all.size());
        assertEquals("FREE_ACCESS", all.get(0).getKind());
        assertEquals(all.get(0).getStartAt().atZone(DriverService.IST).plusMonths(5).toLocalDate(),
                all.get(0).getEndAt().atZone(DriverService.IST).toLocalDate());
        assertEquals(before + 1, taken());

        get("/api/public/app-config", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.customerBooking").value(true))
                .andExpect(jsonPath("$.launch.driver.left").value(999 - before - 1))
                .andExpect(jsonPath("$.launch.driver.offer.en").value("First 999 drivers free: Bike 7 months, Auto 5 months, Car 4 months"))
                .andExpect(jsonPath("$.launch.driver.price.en").value("Monthly price: Bike ₹199, Auto ₹299, Car ₹399. No commission."))
                .andExpect(jsonPath("$.launch.driver.spotsLeft.en").value((999 - before - 1) + " spots left"));
        get("/api/admin/launch-offer", login(TestAccounts.SUPER_ADMIN)).andExpect(status().isOk())
                .andExpect(jsonPath("$.driver.taken").value(before + 1)).andExpect(jsonPath("$.latest[0].name").value("IT Driver AUTO"));
        get("/api/admin/launch-offer", login(TestAccounts.CITY_ADMIN_HYD)).andExpect(status().isForbidden());
    }

    @Test
    void bikeAndCarDriversGetTheirOwnMonths() {
        for (var e : Map.of("BIKE", 7, "CAB", 4).entrySet()) {
            TestDriver d = newDriver(e.getKey(), "HYD", 17.45, 78.40, false, false, true);
            subscriptions.startFreePeriod(d.id(), e.getKey(), true, true);
            DriverSubscription s = subscriptions.history(d.id()).get(0);
            assertEquals(s.getStartAt().atZone(DriverService.IST).plusMonths(e.getValue()).toLocalDate(), s.getEndAt().atZone(DriverService.IST).toLocalDate());
        }
    }

    @Test
    void signUpCountsForEveryoneAndTheRejectedCountCanBeHidden() throws Exception {
        TestDriver d = fresh();
        DriverProfile p = profiles.findById(d.id()).orElseThrow();
        p.setStatus(DriverProfile.REJECTED);
        profiles.save(p);
        int all = jdbc.queryForObject("select count(*) from driver_profiles", Integer.class);
        int waiting = jdbc.queryForObject("select count(*) from driver_profiles where status in ('DRAFT','PENDING','MORE_INFO')", Integer.class);
        int rejected = jdbc.queryForObject("select count(*) from driver_profiles where status = 'REJECTED'", Integer.class);
        assertTrue(rejected >= 1);
        String line = all + " registered · " + waiting + " in process";
        get("/api/public/app-config", null).andExpect(jsonPath("$.launch.driver.counts.en").value(line + " · " + rejected + " rejected"))
                .andExpect(jsonPath("$.launch.bus.counts.te").exists());
        set("launch.counts.rejected_enabled", false);
        get("/api/public/app-config", null).andExpect(jsonPath("$.launch.driver.counts.en").value(line));
    }

    @Test
    void lastSpotGoesToOneDriverAndTheOtherGetsTheNormalTrial() throws Exception {
        TestDriver a = fresh(), b = fresh();
        set("launch.driver.slots", taken() + 1);
        CompletableFuture.allOf(
                CompletableFuture.runAsync(() -> subscriptions.startFreePeriod(a.id(), "AUTO", true, true)),
                CompletableFuture.runAsync(() -> subscriptions.startFreePeriod(b.id(), "AUTO", true, true))).join();
        List<String> kinds = List.of(subscriptions.history(a.id()).get(0).getKind(), subscriptions.history(b.id()).get(0).getKind());
        assertEquals(java.util.Set.of("FREE_ACCESS", "TRIAL"), java.util.Set.copyOf(kinds));
        // No spots: the public page shows the sign-up without an offer
        get("/api/public/app-config", null).andExpect(jsonPath("$.launch.driver.open").value(false))
                .andExpect(jsonPath("$.launch.driver.offer").doesNotExist()).andExpect(jsonPath("$.launch.driver.text.te").exists());
    }

    @Test
    void offerOffGivesTheNormalTrial() {
        set("launch.driver.enabled", false);
        TestDriver d = fresh();
        int before = taken();
        subscriptions.startFreePeriod(d.id(), "AUTO", true, true);
        assertEquals("TRIAL", subscriptions.history(d.id()).get(0).getKind());
        assertEquals(before, taken());
    }

    @Test
    void customerBookingOffRefusesNewBookingsOnly() throws Exception {
        String c = login(TestAccounts.CUSTOMER_MALE);
        Map<String, Object> trip = new HashMap<>(Map.of("pickupLat", 17.44, "pickupLng", 78.38, "dropLat", 17.42, "dropLng", 78.45));
        postJson("/api/localride/estimate", c, trip).andExpect(status().isOk());
        set("customer.booking.enabled", false);
        get("/api/public/app-config", null).andExpect(jsonPath("$.customerBooking").value(false));
        for (String path : List.of("/api/localride/estimate", "/api/localride/rides", "/api/bus/search", "/api/bus/trips/1/lock", "/api/bus/bookings",
                "/api/bus/bookings/quote", "/api/bus/trips/1/waitlist", "/api/bus/resale/1/buy", "/api/friendlyride/trips/1/requests")) {
            postJson(path, c, trip).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CUSTOMER_BOOKING_OFF"));
        }
        call(MockMvcRequestBuilders.post("/api/bus/bookings").header("Accept-Language", "te"), c, trip)
                .andExpect(jsonPath("$.message").value("కస్టమర్ బుకింగ్ ఇంకా మొదలు కాలేదు."));
        // What the customer already has, and driver sign-up, keep working
        get("/api/bus/bookings", c).andExpect(status().isOk());
        get("/api/localride/rides", c).andExpect(status().isOk());
        postJson("/api/driver/start", login(newUser("IT Launch Driver").phone()), Map.of("cityId", city("HYD").getId())).andExpect(status().isOk());
    }

    @Test
    void settingsAreChecked() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN);
        for (var e : Map.of("launch.driver.slots", "-1", "launch.driver.months.bike", "0", "launch.bus.count_by", "SEATS",
                "launch.bus.image", "javascript:alert(1)", "bus.subscription.monthly_fee", "-5", "bus.subscription.from", "tomorrow", "launch.page.title.te", "x".repeat(301)).entrySet()) {
            putJson("/api/admin/settings/" + e.getKey(), sa, Map.of("value", e.getValue(), "reason", "test")).andExpect(status().isBadRequest());
        }
    }
}
