package com.ridebokking.bus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.bus.domain.BusOperator;
import com.ridebokking.bus.domain.BusTrip;
import com.ridebokking.bus.repo.BusRepositories.OperatorRepository;
import com.ridebokking.bus.service.OperatorService;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.testdata.TestAccounts;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** Launch offer for buses: spots by bus or by company, and no monthly fee (or commission) during the free months. */
class LaunchBusOfferIT extends BusItSupport {

    @Autowired SettingsService settings;
    @Autowired JdbcTemplate jdbc;
    @Autowired OperatorService operatorService;
    @Autowired OperatorRepository operators;

    private void set(String key, Object value) { settings.update(key, String.valueOf(value), null, "test"); }

    private int taken(String kind) { return jdbc.queryForObject("select count(*) from launch_offer_grants where kind = ?", Integer.class, kind); }

    private int grants(String kind, Long id) {
        return jdbc.queryForObject("select count(*) from launch_offer_grants where kind = ? and subject_id = ?", Integer.class, kind, id);
    }

    @AfterEach
    void reset() {
        set("launch.bus.slots", 25);
        set("launch.bus.count_by", "OPERATOR");
        set("bus.commission.percent", 0);
        set("bus.subscription.from", java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")));
    }

    /** Moves a trip into its own closed day in the past. */
    private void moveTo(BusTrip t, String day) {
        jdbc.update("update bus_trips set departure_at = cast(? as timestamptz), arrival_at = cast(? as timestamptz) where id = ?",
                day + " 10:00+05:30", day + " 18:00+05:30", t.getId());
    }

    @Test
    void freeBusPaysNoCommissionAndAnotherBusOnTheSameDayDoes() throws Exception {
        set("launch.bus.count_by", "BUS");
        set("bus.commission.percent", 10);
        set("launch.bus.slots", taken("BUS") + 1);
        BusTrip free = newTrip(410), paid = newTrip(411);
        assertThat(grants("BUS", free.getBusId())).isEqualTo(1);
        assertThat(grants("BUS", paid.getBusId())).as("no spot left").isZero();
        get("/api/operator/launch-offer", login(TestAccounts.OPERATOR_OWNER)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].subjectId").value(free.getBusId()));

        String customer = login(TestAccounts.CUSTOMER_MALE);
        BigDecimal a = dec(read(booking(customer, bookAndPay(customer, free.getId(), pax("L5", "Ravi", 35, "MALE"))), "$.totalAmount"));
        BigDecimal b = dec(read(booking(customer, bookAndPay(customer, paid.getId(), pax("L6", "Ravi", 35, "MALE"))), "$.totalAmount"));
        moveTo(free, "2018-03-05");
        moveTo(paid, "2018-03-05");
        jdbc.update("update launch_offer_grants set start_at = timestamptz '2018-01-01', end_at = timestamptz '2018-07-01' where kind = 'BUS' and subject_id = ?", free.getBusId());

        String admin = login(TestAccounts.SUPER_ADMIN);
        ResultActions st = postJson("/api/admin/bus/settlements", admin, Map.of("operatorId", op1(), "from", "2018-03-05", "to", "2018-03-05")).andExpect(status().isOk());
        BigDecimal pct = settings.getDecimal("bus.commission.percent", BigDecimal.TEN);
        BigDecimal commission = b.multiply(pct).divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP);
        assertThat(dec(read(st, "$.grossAmount"))).isEqualByComparingTo(a.add(b));
        assertThat(dec(read(st, "$.launchFreeAmount"))).isEqualByComparingTo(a);
        assertThat(dec(read(st, "$.commissionAmount"))).isEqualByComparingTo(commission);
        assertThat(dec(read(st, "$.netAmount"))).isEqualByComparingTo(a.add(b).subtract(commission));

        // After the free months the same bus pays commission again
        moveTo(free, "2018-07-02");
        ResultActions later = postJson("/api/admin/bus/settlements", admin, Map.of("operatorId", op1(), "from", "2018-07-02", "to", "2018-07-02")).andExpect(status().isOk());
        assertThat(dec(read(later, "$.launchFreeAmount"))).isEqualByComparingTo("0");
        assertThat(dec(read(later, "$.commissionAmount"))).isPositive();
    }

    @Test
    void countedByCompanyTheApprovalTakesOneSpot() throws Exception {
        set("launch.bus.count_by", "OPERATOR");
        BusOperator op = new BusOperator();
        op.setName("Nissy Travels, Pothavaram");
        op.setContactPhone("9876543210");
        op.setOwnerUserId(userId(TestAccounts.CUSTOMER_MALE));
        operators.save(op);
        int buses = taken("BUS"), companies = taken("OPERATOR");
        operatorService.setStatus(op.getId(), "APPROVED", "test", null);
        operatorService.setStatus(op.getId(), "SUSPENDED", "test", null);
        operatorService.setStatus(op.getId(), "APPROVED", "test", null); // back again: no second spot
        assertThat(grants("OPERATOR", op.getId())).isEqualTo(1);
        newTrip(412);
        assertThat(taken("BUS")).isEqualTo(buses);
        get("/api/public/app-config", null).andExpect(jsonPath("$.launch.bus.left").value(25 - companies - 1))
                .andExpect(jsonPath("$.launch.bus.offer.en").value("First 25 bus companies: 3 months free"))
                .andExpect(jsonPath("$.launch.bus.price.en").value("Monthly price: ₹599 per bus. No commission."));
    }

    @Test
    void monthlyFeePerBusIsChargedPerDayAfterTheFreeMonthsAndNoCommission() throws Exception {
        BusOperator op = new BusOperator();
        op.setName("Nissy Travels, Pothavaram");
        op.setContactPhone("9876543211");
        op.setOwnerUserId(userId(TestAccounts.CUSTOMER_MALE));
        op.setStatus("APPROVED");
        operators.save(op);
        jdbc.update("update bus_operators set approved_at = timestamptz '2017-01-01' where id = ?", op.getId());
        Long layout = jdbc.queryForObject("select min(id) from seat_layouts", Long.class);
        for (int i = 0; i < 3; i++) { // two running buses, one switched off that never ran
            jdbc.update("insert into buses (operator_id, registration_number, name, ac, seat_type, layout_id, amenities, active, created_at) "
                    + "values (?, ?, 'Nissy', false, 'SEATER', ?, '', ?, timestamptz '2017-01-01')", op.getId(), "AP39NS" + (op.getId() * 10 + i), layout, i < 2);
        }
        String admin = login(TestAccounts.SUPER_ADMIN);
        // Before the start date: no fee
        ResultActions old = postJson("/api/admin/bus/settlements", admin, Map.of("operatorId", op.getId(), "from", "2017-05-01", "to", "2017-05-30")).andExpect(status().isOk());
        assertThat(dec(read(old, "$.busFee"))).isEqualByComparingTo("0");
        set("bus.subscription.from", "2017-01-01");
        ResultActions full = postJson("/api/admin/bus/settlements", admin, Map.of("operatorId", op.getId(), "from", "2017-06-01", "to", "2017-06-30")).andExpect(status().isOk());
        assertThat((Integer) read(full, "$.busFeeDays")).isEqualTo(60);
        assertThat(dec(read(full, "$.busFee"))).isEqualByComparingTo("1198"); // 2 buses x 599
        assertThat(dec(read(full, "$.commissionAmount"))).isEqualByComparingTo("0");
        assertThat(dec(read(full, "$.netAmount"))).isEqualByComparingTo("-1198");
        // Free until the middle of 10 July: 2 buses are charged for 11 to 30 July
        jdbc.update("insert into launch_offer_grants (kind, subject_id, operator_id, start_at, end_at) values ('OPERATOR', ?, ?, timestamptz '2017-07-01 00:00+05:30', timestamptz '2017-07-10 12:00+05:30')", op.getId(), op.getId());
        ResultActions part = postJson("/api/admin/bus/settlements", admin, Map.of("operatorId", op.getId(), "from", "2017-07-01", "to", "2017-07-30")).andExpect(status().isOk());
        assertThat((Integer) read(part, "$.busFeeDays")).isEqualTo(40);
        assertThat(dec(read(part, "$.busFee"))).isEqualByComparingTo("798.67");
        get("/api/operator/fees", login(TestAccounts.OPERATOR_OWNER)).andExpect(jsonPath("$.monthlyBusFee").value(599.0)).andExpect(jsonPath("$.commissionPercent").value(0.0));
    }
}
