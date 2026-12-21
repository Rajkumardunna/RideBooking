package com.ridebokking.bus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.bus.domain.BusTrip;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.testdata.TestAccounts;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Convenience fee + GST on the fee: Admin settings, fare lines, payment amount, refund rules, settlements and the fee report. */
class ConvenienceFeeIT extends BusItSupport {

    @Autowired SettingsService settings;

    private void set(String key, String value) { settings.update(key, value, null, "test"); }

    @AfterEach
    void defaults() {
        set("bus.convenience_fee.enabled", "false");
        set("bus.convenience_fee.type", "PER_SEAT");
        set("bus.convenience_fee.value", "0");
        set("bus.convenience_fee.max", "0");
        set("bus.convenience_fee.label", "Convenience fee");
        set("bus.convenience_fee.refund_on_customer_cancel", "false");
        set("bus.fee_gst.enabled", "false");
        set("bus.fee_gst.percent", "18");
        set("bus.fee_gst.gstin", "-");
    }

    @Test
    void offByDefaultNothingIsAdded() throws Exception {
        BusTrip trip = newTrip(190);
        String t = login(TestAccounts.CUSTOMER_MALE);
        long id = bookAndPay(t, trip.getId(), pax("U1", "Ravi", 35, "MALE"));
        ResultActions b = booking(t, id).andExpect(jsonPath("$.status").value("CONFIRMED"));
        assertThat(dec(read(b, "$.convenienceFee"))).isZero();
        assertThat(dec(read(b, "$.feeGstAmount"))).isZero();
        assertThat(dec(read(b, "$.totalAmount"))).isEqualByComparingTo(dec(read(b, "$.baseAmount")));
    }

    @Test
    void feeAndGstArePaidKeptOutOfOperatorMoneyAndRefundedByRule() throws Exception {
        set("bus.convenience_fee.enabled", "true");
        set("bus.convenience_fee.type", "PER_SEAT");
        set("bus.convenience_fee.value", "15");
        set("bus.convenience_fee.label", "Booking fee");
        set("bus.fee_gst.enabled", "true");
        set("bus.fee_gst.percent", "18");
        set("bus.fee_gst.gstin", "36ABCDE1234F1Z5");

        BusTrip trip = newTrip(30); // 75% refund tier for the customer
        String t = login(TestAccounts.CUSTOMER_MALE);
        lock(t, trip.getId(), "U3", "U4").andExpect(status().isOk());
        List<Map<String, Object>> px = List.of(pax("U3", "Ravi", 35, "MALE"), pax("U4", "Kiran", 12, "MALE"));
        // Quote shows the fee lines
        ResultActions q = postJson("/api/bus/bookings/quote", t, Map.of("tripId", trip.getId(), "passengers", px)).andExpect(status().isOk())
                .andExpect(jsonPath("$.feeLabel").value("Booking fee")).andExpect(jsonPath("$.gstLabel").value("GST"));
        assertThat(dec(read(q, "$.convenienceFee"))).isEqualByComparingTo("30");
        assertThat(dec(read(q, "$.feeGstAmount"))).isEqualByComparingTo("5.40");
        BigDecimal base = dec(read(q, "$.baseAmount"));
        assertThat(dec(read(q, "$.totalAmount"))).isEqualByComparingTo(base.add(new BigDecimal("35.40")));

        long id = readLong(postJson("/api/bus/bookings", t, Map.of("tripId", trip.getId(), "passengers", px)).andExpect(status().isOk()), "$.id");
        String ref = pay(t, id);
        get("/api/payments/" + ref, t).andExpect(status().isOk())
                .andExpect(r -> assertThat(dec(com.jayway.jsonpath.JsonPath.read(r.getResponse().getContentAsString(), "$.payment.amount")))
                        .isEqualByComparingTo(base.add(new BigDecimal("35.40"))));
        sandbox(t, ref, true).andExpect(status().isOk());

        ResultActions b = booking(t, id).andExpect(jsonPath("$.status").value("CONFIRMED"));
        BigDecimal paid0 = dec(read(b, "$.passengers[0].paidAmount")), paid1 = dec(read(b, "$.passengers[1].paidAmount"));
        assertThat(paid0.add(paid1)).isEqualByComparingTo(base); // operator's money = fares only
        BigDecimal fee0 = dec(read(b, "$.passengers[0].feeShare")).add(dec(read(b, "$.passengers[0].feeGstShare")));
        BigDecimal fee1 = dec(read(b, "$.passengers[1].feeShare")).add(dec(read(b, "$.passengers[1].feeGstShare")));
        assertThat(fee0.add(fee1)).isEqualByComparingTo("35.40");

        // Ticket + PDF carry the fee and the GSTIN
        String token = read(b, "$.ticketToken");
        get("/api/public/booking-tickets/" + token, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.gstin").value("36ABCDE1234F1Z5"))
                .andExpect(r -> assertThat(dec(com.jayway.jsonpath.JsonPath.read(r.getResponse().getContentAsString(), "$.feeGst")))
                        .isEqualByComparingTo("5.40"));
        get("/api/public/booking-tickets/" + token + "/tickets.pdf", null).andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF));

        // Customer cancels seat 1: fee not refunded (default rule), fare at 75%
        long p0 = readLong(b, "$.passengers[0].id");
        ResultActions c = postJson("/api/bus/bookings/" + id + "/cancel", t, Map.of("passengerIds", List.of(p0), "reason", "x"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.passengers[0].feeRefunded").value(false));
        BigDecimal fareBack = paid0.multiply(BigDecimal.valueOf(75)).divide(BigDecimal.valueOf(100), 2, RoundingMode.DOWN);
        assertThat(dec(read(c, "$.totalRefund"))).isEqualByComparingTo(fareBack);

        // Operator cancels the trip: the other seat gets fare + fee + GST back in full
        postJson("/api/operator/trips/" + trip.getId() + "/cancel", login(TestAccounts.OPERATOR_OWNER), Map.of("reason", "Breakdown"))
                .andExpect(status().isOk());
        ResultActions after = booking(t, id).andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(dec(read(after, "$.refundedAmount"))).isEqualByComparingTo(fareBack.add(paid1).add(fee1));
        assertThat(dec(read(after, "$.passengers[1].feeRefundAmount"))).isEqualByComparingTo(fee1);

        // Fee report (Super Admin only)
        String admin = login(TestAccounts.SUPER_ADMIN);
        ResultActions rep = get("/api/admin/bus/fee-report", admin).andExpect(status().isOk());
        assertThat(dec(read(rep, "$.feeCollected"))).isGreaterThanOrEqualTo(new BigDecimal("30"));
        assertThat(dec(read(rep, "$.gstCollected"))).isGreaterThanOrEqualTo(new BigDecimal("5.40"));
        assertThat(dec(read(rep, "$.feeRefunded")).add(dec(read(rep, "$.gstRefunded")))).isGreaterThanOrEqualTo(fee1);
        get("/api/admin/bus/fee-report", login(TestAccounts.CUSTOMER_3)).andExpect(status().isForbidden());
    }

    @Test
    void settingsAreValidated() {
        assertThatThrownBy(() -> set("bus.convenience_fee.type", "DAILY")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> set("bus.convenience_fee.value", "-1")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> set("bus.fee_gst.percent", "40")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> set("bus.fee_gst.gstin", "12345")).isInstanceOf(ApiException.class);
    }
}
