package com.ridebokking.bus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.bus.domain.BusTrip;
import com.ridebokking.bus.domain.TripSeat;
import com.ridebokking.bus.repo.BusRepositories.TripSeatRepository;
import com.ridebokking.bus.repo.BusRepositories.WaitlistRepository;
import com.ridebokking.bus.service.BookingService;
import com.ridebokking.bus.service.SeatLockService;
import com.ridebokking.common.ApiException;
import com.ridebokking.testdata.TestAccounts;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import net.minidev.json.JSONArray;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** The required BookTheBus scenarios, end to end through the real APIs, database and sandbox payment. */
class BusBookingIT extends BusItSupport {

    @Autowired TripSeatRepository seats;
    @Autowired WaitlistRepository waitlist;
    @Autowired SeatLockService seatLocks;
    @Autowired BookingService bookings;

    private TripSeat seat(Long tripId, String number) {
        return seats.findByTripIdOrderByDeckAscRowNoAscColNoAsc(tripId).stream().filter(s -> s.getSeatNumber().equals(number)).findFirst().orElseThrow();
    }

    private void expireLock(Long tripId, String number) {
        TripSeat s = seat(tripId, number);
        s.setLockExpiresAt(Instant.now().minusSeconds(60));
        seats.save(s);
    }

    private String paymentStatus(String token, String ref) throws Exception {
        return read(get("/api/payments/" + ref, token).andExpect(status().isOk()), "$.payment.status");
    }

    // 1
    @Test
    void bookingHappyPathWithSandboxPayment() throws Exception {
        BusTrip trip = newTrip(72);
        String t = login(TestAccounts.CUSTOMER_3);
        long id = book(t, trip.getId(), pax("L5", "Arjun", 30, "MALE"), pax("L6", "Meena", 28, "FEMALE"));
        booking(t, id).andExpect(jsonPath("$.status").value("PENDING_PAYMENT"));
        String ref = pay(t, id);
        sandbox(t, ref, true).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUCCESS"));

        ResultActions b = booking(t, id).andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.passengers.length()").value(2))
                .andExpect(jsonPath("$.passengers[0].status").value("CONFIRMED"));
        String ticketNo = read(b, "$.passengers[0].ticketNo");
        String qr = read(b, "$.passengers[0].qrToken");
        assertThat(ticketNo).startsWith("TKT");
        assertThat(qr).isNotBlank();
        BigDecimal total = dec(read(b, "$.totalAmount"));
        BigDecimal paidSum = dec(read(b, "$.passengers[0].paidAmount")).add(dec(read(b, "$.passengers[1].paidAmount")));
        assertThat(paidSum).isEqualByComparingTo(total);
        assertThat(seat(trip.getId(), "L5").getStatus()).isEqualTo(TripSeat.BOOKED);

        long pid = readLong(b, "$.passengers[0].id");
        get("/api/bus/tickets/" + pid + "/qr.png", t).andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_PNG));
        b.andExpect(jsonPath("$.passengers[0].qrContent").value("RBT:" + qr));
        // Scanning the QR (or opening the WhatsApp link) shows this ticket without sign-in, and nothing private
        get("/api/public/tickets/" + qr, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.ticketNo").value(ticketNo)).andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.seatNumber").value("L5")).andExpect(jsonPath("$.passengerName").value("Arjun"))
                .andExpect(jsonPath("$.operatorPhone").doesNotExist());
        get("/api/public/tickets/" + qr + "/ticket.pdf", null).andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(result -> assertThat(new String(result.getResponse().getContentAsByteArray(), 0, 5)).isEqualTo("%PDF-"));
        get("/api/public/tickets/not-a-real-ticket-token", null).andExpect(status().isNotFound());
        // Booked seat is no longer free for others
        lock(login(TestAccounts.CUSTOMER_MALE), trip.getId(), "L5").andExpect(status().isConflict());
    }

    // 2
    @Test
    void concurrentDoubleBookingOnlyOneWins() throws Exception {
        BusTrip trip = newTrip(80);
        Long a = userId(TestAccounts.CUSTOMER_MALE);
        Long b = userId(TestAccounts.CUSTOMER_3);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Boolean>> results = List.of(a, b).stream().map(u -> pool.submit(() -> {
                start.await();
                try {
                    seatLocks.lock(u, trip.getId(), List.of("L7"));
                    bookings.create(u, new BookingService.BookingRequest(trip.getId(),
                            List.of(new BookingService.PassengerInput("L7", "Racer", 40, "MALE", null, false, null, false)),
                            null, null, null, false, null, null, null, false));
                    return true;
                } catch (ApiException e) {
                    return false;
                }
            })).toList();
            start.countDown();
            int wins = 0;
            for (Future<Boolean> f : results) if (f.get(60, TimeUnit.SECONDS)) wins++;
            assertThat(wins).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
        TripSeat s = seat(trip.getId(), "L7");
        assertThat(s.getStatus()).isEqualTo(TripSeat.LOCKED);
        assertThat(s.getBookingId()).isNotNull();
    }

    // 3
    @Test
    void expiredLockIsReleased() throws Exception {
        BusTrip trip = newTrip(90);
        String a = login(TestAccounts.CUSTOMER_MALE);
        String b = login(TestAccounts.CUSTOMER_3);
        lock(a, trip.getId(), "L8").andExpect(status().isOk());
        lock(b, trip.getId(), "L8").andExpect(status().isConflict());
        expireLock(trip.getId(), "L8");
        seatLocks.releaseExpired(); // the background job may also release it first; either way the seat must be free

        assertThat(seat(trip.getId(), "L8").getStatus()).isEqualTo(TripSeat.AVAILABLE);
        lock(b, trip.getId(), "L8").andExpect(status().isOk());
    }

    // 4
    @Test
    void paymentFailureReleasesSeats() throws Exception {
        BusTrip trip = newTrip(96);
        String t = login(TestAccounts.CUSTOMER_MALE);
        long id = book(t, trip.getId(), pax("L9", "Ravi", 35, "MALE"));
        sandbox(t, pay(t, id), false).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("FAILED"));
        booking(t, id).andExpect(jsonPath("$.status").value("FAILED"));
        assertThat(seat(trip.getId(), "L9").getStatus()).isEqualTo(TripSeat.AVAILABLE);
        lock(login(TestAccounts.CUSTOMER_3), trip.getId(), "L9").andExpect(status().isOk());
    }

    // 5
    @Test
    void lateSuccessAfterLockLostIsRefundedAutomatically() throws Exception {
        BusTrip trip = newTrip(100);
        String a = login(TestAccounts.CUSTOMER_MALE);
        long id = book(a, trip.getId(), pax("L10", "Ravi", 35, "MALE"));
        String ref = pay(a, id);
        expireLock(trip.getId(), "L10");
        seatLocks.releaseExpired();
        String b = login(TestAccounts.CUSTOMER_3);
        lock(b, trip.getId(), "L10").andExpect(status().isOk());

        sandbox(a, ref, true).andExpect(status().isOk());
        assertThat(paymentStatus(a, ref)).isEqualTo("REFUNDED");
        booking(a, id).andExpect(jsonPath("$.status").value("EXPIRED"));
        TripSeat s = seat(trip.getId(), "L10");
        assertThat(s.getStatus()).isEqualTo(TripSeat.LOCKED);
        assertThat(s.getLockedByUserId()).isEqualTo(userId(TestAccounts.CUSTOMER_3));
    }

    // 6
    @Test
    void partialCancellationRefundsByTier() throws Exception {
        BusTrip trip = newTrip(30); // 30 hours before departure → platform tier "24h+" = 75%
        String t = login(TestAccounts.CUSTOMER_MALE);
        long id = bookAndPay(t, trip.getId(), pax("U1", "Ravi", 35, "MALE"), pax("U2", "Kiran", 12, "MALE"));
        ResultActions b = booking(t, id);
        long p1 = readLong(b, "$.passengers[0].id");
        BigDecimal paid1 = dec(read(b, "$.passengers[0].paidAmount"));

        postJson("/api/bus/bookings/" + id + "/cancel/preview", t, Map.of("passengerIds", List.of(p1)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.passengers[0].refundPercent").value(75));
        ResultActions c = postJson("/api/bus/bookings/" + id + "/cancel", t, Map.of("passengerIds", List.of(p1), "reason", "Plan changed"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("PARTIALLY_CANCELLED"))
                .andExpect(jsonPath("$.refundStatus").value("COMPLETED"));
        BigDecimal expected = paid1.multiply(BigDecimal.valueOf(75)).divide(BigDecimal.valueOf(100), 2, RoundingMode.DOWN);
        assertThat(dec(read(c, "$.totalRefund"))).isEqualByComparingTo(expected);

        booking(t, id).andExpect(jsonPath("$.passengers[0].status").value("CANCELLED"))
                .andExpect(jsonPath("$.passengers[1].status").value("CONFIRMED"));
        assertThat(seat(trip.getId(), "U1").getStatus()).isEqualTo(TripSeat.AVAILABLE);
        assertThat(seat(trip.getId(), "U2").getStatus()).isEqualTo(TripSeat.BOOKED);
    }

    // 7
    @Test
    void operatorTripCancellationRefundsInFull() throws Exception {
        BusTrip trip = newTrip(26); // inside the 75% window, but trip cancellation must still refund 100%
        String t = login(TestAccounts.CUSTOMER_FEMALE);
        long id = bookAndPay(t, trip.getId(), pax("L1", "Lakshmi", 29, "FEMALE"));
        BigDecimal total = dec(read(booking(t, id), "$.totalAmount"));
        String ref = paymentRefOf(t, id);

        String owner = login(TestAccounts.OPERATOR_OWNER);
        postJson("/api/operator/trips/" + trip.getId() + "/cancel", owner, Map.of("reason", "Bus breakdown"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ticketsRefunded").value(1));
        ResultActions b = booking(t, id).andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.trip.tripStatus").value("CANCELLED"));
        assertThat(dec(read(b, "$.refundedAmount"))).isEqualByComparingTo(total);
        assertThat(paymentStatus(t, ref)).isEqualTo("REFUNDED");
        // A cancelled trip cannot be booked
        lock(login(TestAccounts.CUSTOMER_3), trip.getId(), "L5").andExpect(status().isConflict());
    }

    private String paymentRefOf(String token, long bookingId) throws Exception {
        JSONArray refs = read(get("/api/payments", token).andExpect(status().isOk()),
                "$.content[?(@.purpose=='BUS_BOOKING' && @.referenceId==" + bookingId + ")].paymentRef");
        return (String) refs.get(0);
    }

    // 8
    @Test
    void resaleRulesAndQrSwap() throws Exception {
        BusTrip trip = newTrip(120);
        String seller = login(TestAccounts.CUSTOMER_MALE);
        long id = bookAndPay(seller, trip.getId(), pax("L11", "Ravi", 35, "MALE"));
        ResultActions b = booking(seller, id);
        long pid = readLong(b, "$.passengers[0].id");
        String oldQr = read(b, "$.passengers[0].qrToken");
        BigDecimal fare = dec(read(b, "$.passengers[0].fare"));

        postJson("/api/bus/resale", seller, Map.of("passengerId", pid, "askingPrice", fare.add(BigDecimal.ONE)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("RESALE_PRICE_OUT_OF_LIMIT"));
        long listing = readLong(postJson("/api/bus/resale", seller, Map.of("passengerId", pid, "askingPrice", fare))
                .andExpect(status().isOk()).andExpect(jsonPath("$.genderRestriction").value("MALE")), "$.id");
        // Listed tickets cannot be cancelled
        postJson("/api/bus/bookings/" + id + "/cancel", seller, Map.of()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LISTED_FOR_RESALE"));

        Map<String, Object> buyBody = Map.of("passengerName", "Arjun", "passengerAge", 30, "method", "UPI");
        // Gender rule: a male ticket cannot go to a female buyer
        String female = login(TestAccounts.CUSTOMER_FEMALE);
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/bus/resale/" + listing + "/buy")
                .header("Idempotency-Key", "it-resale-f-" + listing), female, buyBody).andExpect(status().isForbidden());

        String buyer = login(TestAccounts.CUSTOMER_3);
        String ref = read(call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/bus/resale/" + listing + "/buy")
                .header("Idempotency-Key", "it-resale-m-" + listing), buyer, buyBody).andExpect(status().isOk()), "$.paymentRef");
        sandbox(buyer, ref, true).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUCCESS"));

        // Cannot be bought twice
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/bus/resale/" + listing + "/buy")
                .header("Idempotency-Key", "it-resale-m2-" + listing), buyer, buyBody)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LISTING_NOT_AVAILABLE"));

        get("/api/bus/resale/mine", seller).andExpect(jsonPath("$[?(@.id==" + listing + ")].status").value("SOLD"))
                .andExpect(jsonPath("$[?(@.id==" + listing + ")].payoutStatus").value("RELEASED"));
        booking(seller, id).andExpect(jsonPath("$.passengers[0].status").value("TRANSFERRED"))
                .andExpect(jsonPath("$.passengers[0].qrValid").value(false));

        JSONArray newQrs = read(get("/api/bus/tickets", buyer).andExpect(status().isOk()), "$[?(@.seatNumber=='L11')].qrToken");
        String newQr = (String) newQrs.get(0);
        assertThat(newQr).isNotEqualTo(oldQr);

        String staffT = login(TestAccounts.OPERATOR_BOARDING);
        scan(staffT, trip.getId(), oldQr).andExpect(jsonPath("$.result").value("INVALID"));
        scan(staffT, trip.getId(), newQr).andExpect(jsonPath("$.result").value("BOARDED"))
                .andExpect(jsonPath("$.passengerName").value("Arjun"));
    }

    /** Operator figures of the Admin/Operator analytics for all trips around today. */
    private BigDecimal operatorFigure(String field) throws Exception {
        return dec(read(get("/api/operator/analytics", login(TestAccounts.OPERATOR_OWNER)).andExpect(status().isOk()), "$." + field));
    }

    private long resell(String sellerPhone, String buyerPhone, Long tripId, long bookingId, String seat, String price) throws Exception {
        String seller = login(sellerPhone), buyer = login(buyerPhone);
        long pid = readLong(booking(seller, bookingId), "$.passengers[0].id");
        long listing = readLong(postJson("/api/bus/resale", seller, Map.of("passengerId", pid, "askingPrice", new BigDecimal(price)))
                .andExpect(status().isOk()), "$.id");
        String ref = read(call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/bus/resale/" + listing + "/buy")
                .header("Idempotency-Key", "it-chain-" + listing), buyer, Map.of("passengerName", "Arjun", "passengerAge", 30, "method", "UPI"))
                .andExpect(status().isOk()), "$.paymentRef");
        sandbox(buyer, ref, true).andExpect(status().isOk());
        JSONArray ids = read(get("/api/bus/bookings", buyer).andExpect(status().isOk()),
                "$[?(@.trip.tripId==" + tripId + " && @.passengers[0].seatNumber=='" + seat + "')].id");
        return ((Number) ids.get(0)).longValue();
    }

    @Test
    void resoldTicketIsCountedOnceInOperatorMoney() throws Exception {
        BusTrip trip = newTrip(120);
        BigDecimal revenue0 = operatorFigure("revenue"), net0 = operatorFigure("netRevenue"), bookings0 = operatorFigure("bookings");
        String seller = login(TestAccounts.CUSTOMER_MALE);
        long id = bookAndPay(seller, trip.getId(), pax("L11", "Ravi", 35, "MALE"));
        BigDecimal paid = dec(read(booking(seller, id), "$.passengers[0].paidAmount"));
        assertThat(operatorFigure("revenue").subtract(revenue0)).isEqualByComparingTo(paid);

        // Sold on, below the first price: the money goes to the seller, the operator's figures stay the same.
        resell(TestAccounts.CUSTOMER_MALE, TestAccounts.CUSTOMER_3, trip.getId(), id, "L11", "900");
        assertThat(operatorFigure("revenue").subtract(revenue0)).isEqualByComparingTo(paid);
        assertThat(operatorFigure("bookings").subtract(bookings0)).isEqualByComparingTo("1");

        // Trip cancelled: the last holder is refunded and nothing is left for the operator.
        postJson("/api/operator/trips/" + trip.getId() + "/cancel", login(TestAccounts.OPERATOR_OWNER), Map.of("reason", "Bus breakdown"))
                .andExpect(status().isOk());
        assertThat(operatorFigure("netRevenue")).isEqualByComparingTo(net0);
    }

    @Test
    void ownUnpaidBookingIsExplainedAndCanBeCancelled() throws Exception {
        BusTrip trip = newTrip(120);
        String me = login(TestAccounts.CUSTOMER_MALE), other = login(TestAccounts.CUSTOMER_3);
        long id = book(me, trip.getId(), pax("L11", "Ravi", 35, "MALE"));
        String ref = pay(me, id);
        lock(me, trip.getId(), "L11", "L12").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("UNPAID_BOOKING_EXISTS"))
                .andExpect(jsonPath("$.details.bookingId").value(String.valueOf(id)));
        lock(other, trip.getId(), "L11").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SEAT_NOT_AVAILABLE"));
        // Only the owner can give it up
        postJson("/api/bus/bookings/" + id + "/release", other, null).andExpect(status().isNotFound());
        postJson("/api/bus/bookings/" + id + "/release", me, null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("EXPIRED"));
        postJson("/api/bus/bookings/" + id + "/release", me, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOKING_NOT_PENDING"));
        lock(me, trip.getId(), "L11").andExpect(status().isOk());
        // Money that still arrives for the cancelled booking goes back to the customer
        sandbox(me, ref, true).andExpect(status().isOk());
        assertThat(paymentStatus(me, ref)).isEqualTo("REFUNDED");
        booking(me, id).andExpect(jsonPath("$.status").value("EXPIRED"));
    }

    // 9
    @Test
    void waitlistOfferFlow() throws Exception {
        BusTrip trip = newTrip(130);
        for (TripSeat s : seats.findByTripIdOrderByDeckAscRowNoAscColNoAsc(trip.getId())) {
            if (!s.getSeatNumber().equals("U15")) { s.setStatus(TripSeat.BLOCKED); seats.save(s); }
        }
        String a = login(TestAccounts.CUSTOMER_MALE);
        String b = login(TestAccounts.CUSTOMER_3);
        lock(a, trip.getId(), "U15").andExpect(status().isOk());
        long entry = readLong(postJson("/api/bus/trips/" + trip.getId() + "/waitlist", b, Map.of("seats", 1))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("WAITING")), "$.id");

        postJson("/api/bus/trips/" + trip.getId() + "/unlock", a, Map.of("seats", List.of("U15"))).andExpect(status().isOk());
        assertThat(waitlist.findById(entry).orElseThrow().getStatus()).isEqualTo("OFFERED");
        TripSeat offered = seat(trip.getId(), "U15");
        assertThat(offered.getLockedByUserId()).isEqualTo(userId(TestAccounts.CUSTOMER_3));
        lock(a, trip.getId(), "U15").andExpect(status().isConflict());

        long id = readLong(postJson("/api/bus/bookings", b, Map.of("tripId", trip.getId(), "passengers", List.of(pax("U15", "Arjun", 30, "MALE"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.source").value("WAITLIST")), "$.id");
        sandbox(b, pay(b, id), true).andExpect(status().isOk());
        booking(b, id).andExpect(jsonPath("$.status").value("CONFIRMED"));
        assertThat(waitlist.findById(entry).orElseThrow().getStatus()).isEqualTo("ACCEPTED");
    }

    // 10
    @Test
    void duplicateQrBoardingIsRejected() throws Exception {
        BusTrip trip = newTrip(140);
        String t = login(TestAccounts.CUSTOMER_MALE);
        long id = bookAndPay(t, trip.getId(), pax("L12", "Ravi", 35, "MALE"));
        String qr = read(booking(t, id), "$.passengers[0].qrToken");
        String staffT = login(TestAccounts.OPERATOR_BOARDING);
        scan(staffT, trip.getId(), qr).andExpect(jsonPath("$.result").value("BOARDED"));
        scan(staffT, trip.getId(), qr).andExpect(jsonPath("$.result").value("DUPLICATE"));
        scan(staffT, trip.getId(), "not-a-real-token").andExpect(jsonPath("$.result").value("INVALID"));
        booking(t, id).andExpect(jsonPath("$.passengers[0].boardedAt").isNotEmpty());
    }

    // 11
    @Test
    void operatorsCannotSeeOrChangeOtherOperatorsData() throws Exception {
        BusTrip trip = newTrip(150);
        String t = login(TestAccounts.CUSTOMER_MALE);
        long id = bookAndPay(t, trip.getId(), pax("L13", "Ravi", 35, "MALE"));
        String qr = read(booking(t, id), "$.passengers[0].qrToken");

        String other = login(TestAccounts.OPERATOR2_OWNER);
        get("/api/operator/trips/" + trip.getId() + "/passengers", other).andExpect(status().isNotFound());
        postJson("/api/operator/trips/" + trip.getId() + "/cancel", other, Map.of("reason", "x")).andExpect(status().isNotFound());
        putJson("/api/operator/buses/" + trip.getBusId(), other, Map.of("name", "Hijacked")).andExpect(status().isNotFound());
        postJson("/api/operator/trips/" + trip.getId() + "/status", other, Map.of("status", "DELAYED", "delayMinutes", 30)).andExpect(status().isNotFound());
        scan(other, trip.getId(), qr).andExpect(jsonPath("$.result").value("INVALID"));
        JSONArray otherTrips = read(get("/api/operator/trips", other).andExpect(status().isOk()), "$[?(@.id==" + trip.getId() + ")]");
        assertThat(otherTrips).isEmpty();
        // Ticket is still valid for its own operator, and customers cannot use operator APIs at all
        get("/api/operator/trips/" + trip.getId() + "/passengers", login(TestAccounts.OPERATOR_OWNER)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        get("/api/operator/me", t).andExpect(status().isForbidden());
    }

    // 12
    @Test
    void priceIsFrozenAfterBooking() throws Exception {
        BusTrip trip = newTrip(160);
        String t = login(TestAccounts.CUSTOMER_MALE);
        BigDecimal frozen = dec(read(lock(t, trip.getId(), "L14").andExpect(status().isOk()), "$.seats[0].price"));

        String admin = login(TestAccounts.SUPER_ADMIN);
        Map<String, Object> rule = Map.of("name", "IT surge", "ruleType", "ROUTE", "routeId", trip.getRouteId(), "multiplier", 1.5, "active", true);
        long ruleId = readLong(postJson("/api/admin/bus/pricing-rules", admin, rule).andExpect(status().isOk()), "$.id");
        try {
            JSONArray now = read(get("/api/public/bus/trips/" + trip.getId() + "/seats", null).andExpect(status().isOk()),
                    "$[?(@.seatNumber=='L15')].price");
            assertThat(dec(now.get(0))).isGreaterThan(frozen);

            long id = readLong(postJson("/api/bus/bookings", t, Map.of("tripId", trip.getId(), "passengers", List.of(pax("L14", "Ravi", 35, "MALE"))))
                    .andExpect(status().isOk()), "$.id");
            sandbox(t, pay(t, id), true).andExpect(status().isOk());
            ResultActions b = booking(t, id).andExpect(jsonPath("$.status").value("CONFIRMED"));
            assertThat(dec(read(b, "$.totalAmount"))).isEqualByComparingTo(frozen);
            assertThat(dec(read(b, "$.passengers[0].fare"))).isEqualByComparingTo(frozen);
        } finally {
            Map<String, Object> off = Map.of("name", "IT surge", "ruleType", "ROUTE", "routeId", trip.getRouteId(), "multiplier", 1.5, "active", false);
            putJson("/api/admin/bus/pricing-rules/" + ruleId, admin, off).andExpect(status().isOk());
        }
        // Admin limit: a multiplier above the maximum is refused
        postJson("/api/admin/bus/pricing-rules", admin, Map.of("ruleType", "ROUTE", "routeId", trip.getRouteId(), "multiplier", 3, "active", true))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MULTIPLIER_OUT_OF_LIMIT"));
    }

    @Test
    void ladiesSeatNeedsFemalePassengerAndSearchFindsTrip() throws Exception {
        BusTrip trip = newTrip(170);
        String t = login(TestAccounts.CUSTOMER_MALE);
        lock(t, trip.getId(), "L2").andExpect(status().isOk());
        postJson("/api/bus/bookings", t, Map.of("tripId", trip.getId(), "passengers", List.of(pax("L2", "Ravi", 35, "MALE"))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("LADIES_SEAT"));
        ResultActions s = postJson("/api/public/bus/search", null, Map.of("fromCityId", trip.getFromCityId(), "toCityId", trip.getToCityId(),
                "date", trip.getDepartureAt().atZone(com.ridebokking.bus.service.PricingService.IST).toLocalDate().toString(), "sort", "LOWEST_PRICE"))
                .andExpect(status().isOk());
        JSONArray found = read(s, "$[?(@.tripId==" + trip.getId() + ")]");
        assertThat(found).hasSize(1);
    }

    @Test
    void strangerOfTheOtherGenderIsNeverSeatedNextToYou() throws Exception {
        BusTrip trip = newTrip(171);
        String woman = login(TestAccounts.CUSTOMER_FEMALE);
        String man = login(TestAccounts.CUSTOMER_MALE);
        // A woman books L5 (L5 and L6 are side by side; L4 is across the walkway).
        bookAndPay(woman, trip.getId(), pax("L5", "Sita", 30, "FEMALE"));
        ResultActions map = get("/api/public/bus/trips/" + trip.getId() + "/seats", null).andExpect(status().isOk());
        assertThat((List<Object>) read(map, "$[?(@.seatNumber=='L6')].genderOnly")).containsExactly("FEMALE");
        assertThat((List<?>) read(map, "$[?(@.seatNumber=='L4')].genderOnly")).allMatch(java.util.Objects::isNull);
        // A man from another booking cannot take L6; a woman (even booked by a man's account) can.
        lock(man, trip.getId(), "L6").andExpect(status().isOk());
        postJson("/api/bus/bookings", man, Map.of("tripId", trip.getId(), "passengers", List.of(pax("L6", "Ravi", 35, "MALE"))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SEAT_GENDER_RULE"));
        postJson("/api/bus/bookings", man, Map.of("tripId", trip.getId(), "passengers", List.of(pax("L6", "Lakshmi", 60, "FEMALE"))))
                .andExpect(status().isOk());
        // People in one booking may sit together in any mix; the seat across the walkway is free for anyone.
        bookAndPay(man, trip.getId(), pax("L8", "Ravi", 35, "MALE"), pax("L9", "Sita", 33, "FEMALE"));
        book(man, trip.getId(), pax("L4", "Ravi", 35, "MALE"));
    }
}
