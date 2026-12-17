package com.ridebokking.bus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.bus.domain.BusTrip;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.testdata.TestAccounts;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** How RideBooking earns from an operator: commission (own rate), fee per seat sold outside, monthly API fee. */
class OperatorFeesIT extends BusItSupport {

    @Autowired SettingsService settings;
    @Autowired JdbcTemplate jdbc;


    @Test
    void settlementTakesCommissionOutsideSeatFeeAndApiFee() throws Exception {
        String owner = login(TestAccounts.OPERATOR_OWNER);
        String admin = login(TestAccounts.SUPER_ADMIN);
        Long op = op1();
        try {
            settings.update("bus.partner.outside_seat_fee", "20", null, "test");
            settings.update("bus.partner.monthly_fee", "300", null, "test");
            // Only Super Admin sets an operator's own commission, with a reason
            putJson("/api/admin/bus/operators/" + op + "/commission", admin, Map.of("percent", 8)).andExpect(status().isBadRequest());
            putJson("/api/admin/bus/operators/" + op + "/commission", login(TestAccounts.CITY_ADMIN_HYD), Map.of("percent", 8, "reason", "x"))
                    .andExpect(status().isForbidden());
            putJson("/api/admin/bus/operators/" + op + "/commission", admin, Map.of("percent", 8, "reason", "Launch deal"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.commissionPercent").value(8.0));
            // The operator sees what it pays
            get("/api/operator/fees", owner).andExpect(status().isOk()).andExpect(jsonPath("$.commissionPercent").value(8.0))
                    .andExpect(jsonPath("$.ownCommission").value(true)).andExpect(jsonPath("$.outsideSeatFee").value(20.0));

            BusTrip trip = newTrip(320);
            String customer = login(TestAccounts.CUSTOMER_MALE);
            long booking = bookAndPay(customer, trip.getId(), pax("L5", "Ravi", 35, "MALE"));
            BigDecimal paid = dec(read(booking(customer, booking), "$.totalAmount"));
            postJson("/api/operator/trips/" + trip.getId() + "/seats/hold", owner, Map.of("seats", List.of("L9", "L10", "L11"), "reason", "OUTSIDE"))
                    .andExpect(status().isOk());
            postJson("/api/operator/trips/" + trip.getId() + "/seats/release", owner, Map.of("seats", List.of("L11"))).andExpect(status().isOk()); // cancelled: free
            postJson("/api/operator/trips/" + trip.getId() + "/seats/hold", owner, Map.of("seats", List.of("L12"), "reason", "QUOTA")).andExpect(status().isOk()); // kept: free

            // Move this trip into a closed past period of its own; an API key was active on that day
            jdbc.update("update bus_trips set departure_at = timestamptz '2020-01-05 10:00+05:30', arrival_at = timestamptz '2020-01-05 18:00+05:30' where id = ?", trip.getId());
            jdbc.update("update outside_seat_sales set departure_at = timestamptz '2020-01-05 10:00+05:30' where trip_id = ?", trip.getId());
            jdbc.update("insert into operator_api_keys (operator_id, name, key_prefix, key_hash, created_at, revoked_at) values (?, 'old', 'rbp_old', ?, timestamptz '2020-01-01 00:00+05:30', timestamptz '2020-01-10 00:00+05:30')",
                    op, "feesit" + System.nanoTime());

            ResultActions st = postJson("/api/admin/bus/settlements", admin, Map.of("operatorId", op, "from", "2020-01-05", "to", "2020-01-05"))
                    .andExpect(status().isOk());
            BigDecimal commission = paid.multiply(new BigDecimal("0.08")).setScale(2, java.math.RoundingMode.HALF_UP);
            assertThat(dec(read(st, "$.grossAmount"))).isEqualByComparingTo(paid);
            assertThat(dec(read(st, "$.commissionPercent"))).isEqualByComparingTo("8");
            assertThat(dec(read(st, "$.commissionAmount"))).isEqualByComparingTo(commission);
            assertThat((Integer) read(st, "$.outsideSeats")).isEqualTo(2);
            assertThat(dec(read(st, "$.outsideSeatFee"))).isEqualByComparingTo("40");
            assertThat(dec(read(st, "$.apiFee"))).isEqualByComparingTo("10"); // 1 day of 300 a month
            assertThat(dec(read(st, "$.netAmount"))).isEqualByComparingTo(paid.subtract(commission).subtract(new BigDecimal("50")));
        } finally {
            settings.update("bus.partner.outside_seat_fee", "0", null, "test");
            settings.update("bus.partner.monthly_fee", "0", null, "test");
            Map<String, Object> reset = new HashMap<>();
            reset.put("percent", null);
            reset.put("reason", "test end");
            putJson("/api/admin/bus/operators/" + op + "/commission", admin, reset).andExpect(status().isOk());
        }
    }
}
