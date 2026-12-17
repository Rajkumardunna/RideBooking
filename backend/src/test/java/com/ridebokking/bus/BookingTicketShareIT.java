package com.ridebokking.bus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.bus.domain.BusTrip;
import com.ridebokking.testdata.TestAccounts;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** One share (page, PDF, WhatsApp link) and ONE QR for all seats of a booking; boarding staff board every seat with one scan. */
class BookingTicketShareIT extends BusItSupport {

    private ResultActions scanRaw(String staffToken, Long tripId, String qr) throws Exception {
        return postJson("/api/operator/boarding/scan", staffToken, Map.of("tripId", tripId, "qr", qr)).andExpect(status().isOk());
    }

    @Test
    void oneQrShowsAndBoardsAllSeatsOfTheBooking() throws Exception {
        BusTrip trip = newTrip(180);
        String t = login(TestAccounts.CUSTOMER_3);
        long id = bookAndPay(t, trip.getId(), pax("U5", "Arjun", 30, "MALE"), pax("U6", "Meena", 28, "FEMALE"), pax("U7", "Kiran", 12, "MALE"));
        ResultActions b = booking(t, id).andExpect(jsonPath("$.status").value("CONFIRMED"));
        String token = read(b, "$.ticketToken");
        assertThat(token).isNotBlank();
        b.andExpect(jsonPath("$.ticketQrContent").value("RBB:" + token));
        String seatQr = read(b, "$.passengers[0].qrToken");

        // Public booking ticket: all 3 seats, no seat QR tokens, nothing private
        get("/api/public/booking-tickets/" + token, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true)).andExpect(jsonPath("$.validSeats").value(3))
                .andExpect(jsonPath("$.tickets.length()").value(3))
                .andExpect(jsonPath("$.tickets[*].seatNumber", containsInAnyOrder("U5", "U6", "U7")))
                .andExpect(jsonPath("$.tickets[*].passengerName", hasItem("Kiran")))
                .andExpect(jsonPath("$.tickets[0].qrContent").doesNotExist())
                .andExpect(jsonPath("$.qrContent").value("RBB:" + token))
                .andExpect(jsonPath("$.operatorPhone").doesNotExist());
        get("/api/public/booking-tickets/" + token + "/tickets.pdf", null).andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(r -> assertThat(new String(r.getResponse().getContentAsByteArray(), 0, 5)).isEqualTo("%PDF-"));
        get("/api/public/booking-tickets/" + token + "/qr.png", null).andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG));
        get("/api/public/booking-tickets/not-a-real-token", null).andExpect(status().isNotFound());
        // A seat token is not a booking token
        get("/api/public/booking-tickets/" + seatQr, null).andExpect(status().isNotFound());

        // Another customer sees no booking token; another operator cannot board it
        String other = login(TestAccounts.OPERATOR2_OWNER);
        scanRaw(other, trip.getId(), "RBB:" + token).andExpect(jsonPath("$.result").value("INVALID"));
        scanRaw(login(TestAccounts.OPERATOR_BOARDING), trip.getId() + 999999, "RBB:" + token).andExpect(jsonPath("$.result").value("WRONG_TRIP"));

        // One scan boards all three seats
        String staffT = login(TestAccounts.OPERATOR_BOARDING);
        scanRaw(staffT, trip.getId(), "RBB:" + token).andExpect(jsonPath("$.result").value("BOARDED"))
                .andExpect(jsonPath("$.bookingRef").isNotEmpty())
                .andExpect(jsonPath("$.seats.length()").value(3))
                .andExpect(jsonPath("$.seats[1].result").value("BOARDED"))
                .andExpect(jsonPath("$.seats[*].seatNumber", containsInAnyOrder("U5", "U6", "U7")));
        booking(t, id).andExpect(jsonPath("$.passengers[2].boardedAt").isNotEmpty());
        // Second scan, the link form, or a seat QR: already boarded
        scanRaw(staffT, trip.getId(), "https://rb.example/b/" + token).andExpect(jsonPath("$.result").value("DUPLICATE"));
        scanRaw(staffT, trip.getId(), "RBT:" + seatQr).andExpect(jsonPath("$.result").value("DUPLICATE"));
        get("/api/public/booking-tickets/" + token, null).andExpect(jsonPath("$.boardedSeats").value(3));
    }

    @Test
    void cancelledSeatIsListedButNotBoarded() throws Exception {
        BusTrip trip = newTrip(181);
        String t = login(TestAccounts.CUSTOMER_MALE);
        long id = bookAndPay(t, trip.getId(), pax("U9", "Ravi", 35, "MALE"), pax("U10", "Kumar", 40, "MALE"));
        ResultActions b = booking(t, id);
        String token = read(b, "$.ticketToken");
        long p1 = readLong(b, "$.passengers[0].id");
        String keptSeat = read(b, "$.passengers[1].seatNumber");
        postJson("/api/bus/bookings/" + id + "/cancel", t, Map.of("passengerIds", List.of(p1), "reason", "Plan changed")).andExpect(status().isOk());

        get("/api/public/booking-tickets/" + token, null).andExpect(jsonPath("$.validSeats").value(1))
                .andExpect(jsonPath("$.tickets[0].valid").value(false));
        // Typed without the prefix works too
        scanRaw(login(TestAccounts.OPERATOR_BOARDING), trip.getId(), token).andExpect(jsonPath("$.result").value("BOARDED"))
                .andExpect(jsonPath("$.seatNumber").value(keptSeat))
                .andExpect(jsonPath("$.seats[0].result").value("INVALID"))
                .andExpect(jsonPath("$.seats[1].result").value("BOARDED"));

    }

    @Test
    void fullyCancelledBookingTicketIsNotValid() throws Exception {
        BusTrip trip = newTrip(182);
        String t = login(TestAccounts.CUSTOMER_MALE);
        long id = bookAndPay(t, trip.getId(), pax("U12", "Ravi", 35, "MALE"), pax("U13", "Kumar", 40, "MALE"));
        String token = read(booking(t, id), "$.ticketToken");
        postJson("/api/bus/bookings/" + id + "/cancel", t, Map.of("reason", "Plan changed")).andExpect(status().isOk());
        get("/api/public/booking-tickets/" + token, null).andExpect(jsonPath("$.valid").value(false)).andExpect(jsonPath("$.validSeats").value(0));
        get("/api/public/booking-tickets/" + token + "/qr.png", null).andExpect(status().isConflict());
        booking(t, id).andExpect(jsonPath("$.ticketToken").doesNotExist());
        scanRaw(login(TestAccounts.OPERATOR_BOARDING), trip.getId(), "RBB:" + token).andExpect(jsonPath("$.result").value("INVALID"));
    }

    @Test
    void staffCanChooseWhichSeatsBoardFromABookingQr() throws Exception {
        BusTrip trip = newTrip(183);
        String t = login(TestAccounts.CUSTOMER_3);
        long id = bookAndPay(t, trip.getId(), pax("U5", "Arjun", 30, "MALE"), pax("U6", "Meena", 28, "FEMALE"), pax("U7", "Kiran", 12, "MALE"));
        String token = read(booking(t, id), "$.ticketToken");
        String staffT = login(TestAccounts.OPERATOR_BOARDING);

        // Preview lists the seats and boards nobody
        postJson("/api/operator/boarding/scan", staffT, Map.of("tripId", trip.getId(), "qr", "RBB:" + token, "preview", true))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("PREVIEW"))
                .andExpect(jsonPath("$.seats.length()").value(3))
                .andExpect(jsonPath("$.seats[*].result", containsInAnyOrder("READY", "READY", "READY")));
        booking(t, id).andExpect(jsonPath("$.passengers[0].boardedAt").doesNotExist());

        // A seat that is not in the booking is refused
        postJson("/api/operator/boarding/scan", staffT, Map.of("tripId", trip.getId(), "qr", "RBB:" + token, "seats", List.of("U5", "Z99")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SEAT_NOT_IN_BOOKING"));

        // Board only U5 and U7; U6 waits
        postJson("/api/operator/boarding/scan", staffT, Map.of("tripId", trip.getId(), "qr", "RBB:" + token, "seats", List.of("U5", "U7")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("BOARDED"))
                .andExpect(jsonPath("$.seatNumber").value(org.hamcrest.Matchers.allOf(org.hamcrest.Matchers.containsString("U5"),
                        org.hamcrest.Matchers.containsString("U7"), org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("U6")))))
                .andExpect(jsonPath("$.seats[?(@.seatNumber=='U6')].result").value(hasItem("NOT_SELECTED")));
        get("/api/public/booking-tickets/" + token, null).andExpect(jsonPath("$.boardedSeats").value(2));

        // Choosing an already boarded seat again: nothing new boards
        postJson("/api/operator/boarding/scan", staffT, Map.of("tripId", trip.getId(), "qr", "RBB:" + token, "seats", List.of("U5")))
                .andExpect(jsonPath("$.result").value("DUPLICATE"));
        // Later the default scan boards the rest (U6)
        scanRaw(staffT, trip.getId(), "RBB:" + token).andExpect(jsonPath("$.result").value("BOARDED"))
                .andExpect(jsonPath("$.seatNumber").value("U6"));
        get("/api/public/booking-tickets/" + token, null).andExpect(jsonPath("$.boardedSeats").value(3));
    }
}
