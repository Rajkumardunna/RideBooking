package com.ridebokking.bus;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.bus.domain.BusTrip;
import com.ridebokking.testdata.TestAccounts;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** A trip that is over shows as Completed even when the operator never pressed "Arrived"; stored statuses stay the same. */
class FinishedTripIT extends BusItSupport {

    @Autowired private JdbcTemplate jdbc;

    /** Moves the trip so that it arrived this many minutes ago. */
    private void arrivedMinutesAgo(Long tripId, int minutes) {
        jdbc.update("update bus_trips set departure_at = now() - make_interval(mins => ?), arrival_at = now() - make_interval(mins => ?) where id = ?",
                minutes + 300, minutes, tripId);
    }

    @Test
    void aPastTripShowsCompletedAndCanBeRated() throws Exception {
        BusTrip trip = newTrip(200);
        String t = login(TestAccounts.CUSTOMER_3);
        long id = bookAndPay(t, trip.getId(), pax("U3", "Nissy", 30, "FEMALE"));
        booking(t, id).andExpect(jsonPath("$.displayStatus").value("CONFIRMED")).andExpect(jsonPath("$.trip.tripStatus").value("SCHEDULED"));

        // Arrived 30 minutes ago: still inside the 60 minutes of Admin > Settings
        arrivedMinutesAgo(trip.getId(), 30);
        booking(t, id).andExpect(jsonPath("$.displayStatus").value("CONFIRMED"));
        postJson("/api/bus/bookings/" + id + "/rating", t, Map.of("rating", 5)).andExpect(status().isConflict());

        arrivedMinutesAgo(trip.getId(), 90);
        booking(t, id).andExpect(jsonPath("$.displayStatus").value("COMPLETED")).andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.trip.tripStatus").value("ARRIVED"));
        get("/api/bus/bookings/" + id + "/tracking", t).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ARRIVED"));

        // A late bus, and a bus that still sends its position, are not finished
        jdbc.update("update bus_trips set delay_minutes = 60 where id = ?", trip.getId());
        booking(t, id).andExpect(jsonPath("$.displayStatus").value("CONFIRMED"));
        jdbc.update("update bus_trips set delay_minutes = 0, location_updated_at = now() where id = ?", trip.getId());
        booking(t, id).andExpect(jsonPath("$.displayStatus").value("CONFIRMED"));
        jdbc.update("update bus_trips set location_updated_at = null where id = ?", trip.getId());

        postJson("/api/bus/bookings/" + id + "/rating", t, Map.of("rating", 5)).andExpect(status().isOk());
        org.junit.jupiter.api.Assertions.assertEquals("SCHEDULED",
                jdbc.queryForObject("select status from bus_trips where id = ?", String.class, trip.getId()));
    }

    @Test
    void aCancelledTripNeverShowsCompleted() throws Exception {
        BusTrip trip = newTrip(201);
        String t = login(TestAccounts.CUSTOMER_3);
        long id = bookAndPay(t, trip.getId(), pax("U4", "Nissy", 30, "FEMALE"));
        postJson("/api/admin/bus/trips/" + trip.getId() + "/cancel", login(TestAccounts.SUPER_ADMIN), Map.of("reason", "test")).andExpect(status().isOk());
        arrivedMinutesAgo(trip.getId(), 500);
        booking(t, id).andExpect(jsonPath("$.displayStatus").value("CANCELLED")).andExpect(jsonPath("$.trip.tripStatus").value("CANCELLED"));
    }
}
