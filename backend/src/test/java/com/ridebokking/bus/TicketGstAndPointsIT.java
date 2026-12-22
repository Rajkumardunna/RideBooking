package com.ridebokking.bus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.ridebokking.bus.domain.BusTrip;
import com.ridebokking.bus.service.LoyaltyService;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.testdata.TestAccounts;
import com.ridebokking.user.UserRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** GST on the ticket fare, CGST/SGST/IGST lines, and reward points that start again from zero after use. */
class TicketGstAndPointsIT extends BusItSupport {

    @Autowired SettingsService settings;
    @Autowired LoyaltyService loyalty;
    @Autowired UserRepository users;

    private void set(String key, String value) { settings.update(key, value, null, "test"); }

    @AfterEach
    void defaults() throws Exception {
        set("bus.convenience_fee.enabled", "false");
        set("bus.convenience_fee.value", "0");
        set("bus.fee_gst.enabled", "false");
        set("bus.ticket_gst.enabled", "false");
        set("bus.ticket_gst.applies_to", "ALL");
        set("bus.ticket_gst.base", "AFTER_DISCOUNT");
        set("bus.gst.home_state", "-");
        set("bus.loyalty.reset_after_use", "true");
        ownGst(false);
    }

    private void ownGst(boolean own) throws Exception {
        putJson("/api/admin/bus/operators/" + op1() + "/own-gst", login(TestAccounts.SUPER_ADMIN), Map.of("chargesOwnGst", own, "reason", "test"))
                .andExpect(status().isOk());
    }

    private ResultActions quote(String t, BusTrip trip, List<Map<String, Object>> px, boolean points) throws Exception {
        return postJson("/api/bus/bookings/quote", t, Map.of("tripId", trip.getId(), "passengers", px, "useLoyaltyPoints", points)).andExpect(status().isOk());
    }

    private static List<String> labels(ResultActions r) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.taxLines[*].label");
    }

    @Test
    void ticketGstIsAddedSplitKeptFromTheOperatorAndRefunded() throws Exception {
        set("bus.convenience_fee.enabled", "true");
        set("bus.convenience_fee.value", "15");
        set("bus.fee_gst.enabled", "true");
        set("bus.ticket_gst.enabled", "true");
        BusTrip trip = newTrip(30); // 75% refund tier
        String t = login(TestAccounts.CUSTOMER_MALE);
        lock(t, trip.getId(), "U3", "U4").andExpect(status().isOk());
        List<Map<String, Object>> px = List.of(pax("U3", "Ravi", 35, "MALE"), pax("U4", "Kiran", 12, "MALE"));

        ResultActions q = quote(t, trip, px, false);
        BigDecimal base = dec(read(q, "$.baseAmount"));
        BigDecimal ticketGst = dec(read(q, "$.ticketGstAmount"));
        assertThat(ticketGst).isEqualByComparingTo(base.multiply(new BigDecimal("0.05")));
        assertThat(labels(q)).containsExactly("CGST 2.5% on ticket fare", "SGST 2.5% on ticket fare", "CGST 9% on convenience fee", "SGST 9% on convenience fee");
        assertThat(dec(read(q, "$.taxLines[2].amount"))).isEqualByComparingTo("2.70");
        BigDecimal total = base.add(ticketGst).add(new BigDecimal("35.40"));
        assertThat(dec(read(q, "$.totalAmount"))).isEqualByComparingTo(total);

        // Boarding city in another state than the home state = IGST; same state (any letter case) = CGST + SGST
        set("bus.gst.home_state", "Some Other State");
        assertThat(labels(quote(t, trip, px, false))).startsWith("IGST 5% on ticket fare");
        set("bus.gst.home_state", "-");
        // Which buses, and operators that charge their own GST
        set("bus.ticket_gst.applies_to", "NON_AC");
        assertThat(dec(read(quote(t, trip, px, false), "$.ticketGstAmount"))).isZero();
        set("bus.ticket_gst.applies_to", "AC");
        ownGst(true);
        assertThat(dec(read(quote(t, trip, px, false), "$.ticketGstAmount"))).isZero();
        ownGst(false);

        long id = readLong(postJson("/api/bus/bookings", t, Map.of("tripId", trip.getId(), "passengers", px)).andExpect(status().isOk()), "$.id");
        sandbox(t, pay(t, id), true).andExpect(status().isOk());
        ResultActions b = booking(t, id).andExpect(jsonPath("$.status").value("CONFIRMED"));
        assertThat(dec(read(b, "$.totalAmount"))).isEqualByComparingTo(total);
        assertThat(labels(b)).hasSize(4);
        BigDecimal paid0 = dec(read(b, "$.passengers[0].paidAmount")), paid1 = dec(read(b, "$.passengers[1].paidAmount"));
        BigDecimal gst0 = dec(read(b, "$.passengers[0].ticketGstShare")), gst1 = dec(read(b, "$.passengers[1].ticketGstShare"));
        assertThat(paid0.add(paid1)).isEqualByComparingTo(base); // operator's money = fares only
        assertThat(gst0.add(gst1)).isEqualByComparingTo(ticketGst);

        String token = read(b, "$.ticketToken");
        ResultActions pub = get("/api/public/booking-tickets/" + token, null).andExpect(status().isOk());
        assertThat(labels(pub)).hasSize(4);
        get("/api/public/booking-tickets/" + token + "/tickets.pdf", null).andExpect(status().isOk()).andExpect(content().contentType("application/pdf"));

        // Customer cancels one seat: fare and its GST at 75%, fee not refunded
        long p0 = readLong(b, "$.passengers[0].id");
        ResultActions c = postJson("/api/bus/bookings/" + id + "/cancel", t, Map.of("passengerIds", List.of(p0), "reason", "x")).andExpect(status().isOk());
        BigDecimal back0 = paid0.add(gst0).multiply(new BigDecimal("0.75"));
        assertThat(dec(read(c, "$.totalRefund"))).isEqualByComparingTo(back0);
        // Trip cancelled: the other seat gets everything back
        postJson("/api/operator/trips/" + trip.getId() + "/cancel", login(TestAccounts.OPERATOR_OWNER), Map.of("reason", "Breakdown")).andExpect(status().isOk());
        ResultActions after = booking(t, id);
        assertThat(dec(read(after, "$.refundedAmount"))).isEqualByComparingTo(back0.add(paid1).add(gst1).add(new BigDecimal("17.70")));

        ResultActions rep = get("/api/admin/bus/fee-report", login(TestAccounts.SUPER_ADMIN)).andExpect(status().isOk());
        assertThat(dec(read(rep, "$.ticketGstCollected"))).isGreaterThanOrEqualTo(ticketGst);
        BigDecimal split = dec(read(rep, "$.netCgst")).add(dec(read(rep, "$.netSgst"))).add(dec(read(rep, "$.netIgst"))).add(dec(read(rep, "$.netUnsplitGst")));
        assertThat(split).isEqualByComparingTo(dec(read(rep, "$.netGst")).add(dec(read(rep, "$.netTicketGst"))));
    }

    @Test
    void usingPointsClearsTheRestAndACancelledBookingGivesThemBack() throws Exception {
        String t = login(TestAccounts.CUSTOMER_3);
        Long user = users.findByPhone(TestAccounts.CUSTOMER_3).orElseThrow().getId();
        loyalty.takeBack(user, loyalty.balance(user), "it-clean:" + UUID.randomUUID());
        loyalty.earn(user, 5000, "FESTIVAL", "it:" + UUID.randomUUID());
        assertThat(loyalty.summary(user).history().get(0).getExpiresAt()).isBefore(Instant.now().plus(Duration.ofDays(31))); // 30 days by default

        BusTrip trip = newTrip(190); // full refund tier or best tier
        lock(t, trip.getId(), "U1").andExpect(status().isOk());
        List<Map<String, Object>> px = List.of(pax("U1", "Ravi", 35, "MALE"));
        ResultActions q = quote(t, trip, px, true);
        int used = JsonPath.read(q.andReturn().getResponse().getContentAsString(), "$.loyaltyPointsUsed");
        assertThat(used).isPositive();
        List<String> notes = JsonPath.read(q.andReturn().getResponse().getContentAsString(), "$.notes");
        assertThat(notes).anyMatch(n -> n.contains((5000 - used) + " points are cleared"));

        long id = readLong(postJson("/api/bus/bookings", t, Map.of("tripId", trip.getId(), "passengers", px, "useLoyaltyPoints", true)).andExpect(status().isOk()), "$.id");
        assertThat(loyalty.balance(user)).isEqualTo(5000 - used); // nothing is cleared before the money arrives
        sandbox(t, pay(t, id), true).andExpect(status().isOk());
        int earned = loyalty.pointsFor(dec(read(booking(t, id), "$.totalAmount")));
        assertThat(loyalty.balance(user)).isEqualTo(earned); // starts again: only this booking's points

        postJson("/api/bus/bookings/" + id + "/cancel", t, Map.of("reason", "x")).andExpect(status().isOk());
        assertThat(loyalty.balance(user)).isEqualTo(5000); // used + cleared points come back, earned points go

        // Switch off: left-over points stay
        set("bus.loyalty.reset_after_use", "false");
        BusTrip trip2 = newTrip(190);
        lock(t, trip2.getId(), "U1").andExpect(status().isOk());
        long id2 = readLong(postJson("/api/bus/bookings", t, Map.of("tripId", trip2.getId(), "passengers", px, "useLoyaltyPoints", true)).andExpect(status().isOk()), "$.id");
        sandbox(t, pay(t, id2), true).andExpect(status().isOk());
        assertThat(loyalty.balance(user)).isGreaterThan(5000 - used - 1);
    }

    @Test
    void newSettingsAreValidated() throws Exception {
        assertThatThrownBy(() -> set("bus.ticket_gst.split", "HALF")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> set("bus.ticket_gst.applies_to", "BUS")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> set("bus.ticket_gst.percent", "40")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> set("bus.loyalty.expiry_days", "0")).isInstanceOf(ApiException.class);
        putJson("/api/admin/bus/operators/" + op1() + "/own-gst", login(TestAccounts.CUSTOMER_3), Map.of("chargesOwnGst", true, "reason", "x"))
                .andExpect(status().isForbidden());
    }
}
