package com.ridebokking.bus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.ridebokking.bus.domain.BusTrip;
import com.ridebokking.bus.service.PricingService;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.testdata.TestAccounts;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** Date of birth at sign-up and in the profile, and the birthday offer: who gets it, once per birthday, refunds, who pays. */
class BirthdayOfferIT extends BusItSupport {

    private static final AtomicInteger PHONE = new AtomicInteger(1);
    @Autowired SettingsService settings;
    @Autowired JdbcTemplate jdbc;
    private Map<String, String> before;
    private final LocalDate today = LocalDate.now(PricingService.IST);
    /** Born today, 30 years ago (29 February births have their own unit test). */
    private final LocalDate bornToday = today.minusYears(30).getDayOfMonth() == today.getDayOfMonth() ? today.minusYears(30) : today.minusYears(28);

    private void set(String key, String value) { settings.update(key, value, null, "test"); }

    @BeforeEach
    void turnOn() {
        before = new HashMap<>();
        settings.byCategory("BIRTHDAY").forEach(s -> before.put(s.getKey(), s.getValue()));
        assertThat(before.get("bus.birthday.enabled")).isEqualTo("false"); // off until Super Admin turns it on
        set("bus.birthday.enabled", "true");
        set("bus.birthday.max_discount", "0");
    }

    @AfterEach
    void restore() { before.forEach(this::set); }

    private ResultActions register(String phone, LocalDate dob) throws Exception {
        String code = read(postJson("/api/auth/otp/send", null, Map.of("phone", phone, "purpose", "REGISTER")).andExpect(status().isOk()), "$.testOtp");
        Map<String, Object> m = new LinkedHashMap<>(Map.of("phone", phone, "otp", code, "fullName", "Birthday Tester", "password", "Secret@123"));
        if (dob != null) m.put("dateOfBirth", dob.toString());
        return postJson("/api/auth/register", null, m);
    }

    private static String phone() { return "97555" + String.format("%05d", PHONE.getAndIncrement()); }

    private String customer(LocalDate dob) throws Exception { return read(register(phone(), dob).andExpect(status().isOk()), "$.accessToken"); }

    private static List<Map<String, Object>> two(String a, String b) { return List.of(pax(a, "Ravi", 35, "MALE"), pax(b, "Kiran", 12, "MALE")); }

    private ResultActions quote(String t, BusTrip trip, List<Map<String, Object>> px) throws Exception {
        return postJson("/api/bus/bookings/quote", t, Map.of("tripId", trip.getId(), "passengers", px)).andExpect(status().isOk());
    }

    private static BigDecimal bday(ResultActions r) throws Exception { return dec(read(r, "$.birthdayDiscount")); }

    @Test
    void halfOffOneTicketOnTheBirthdayOnceAndRefundsNeverExceedWhatWasPaid() throws Exception {
        String t = customer(bornToday);
        get("/api/bus/birthday-offer", t).andExpect(jsonPath("$.state").value("ACTIVE")).andExpect(jsonPath("$.title").value("Happy birthday, Birthday!"));
        BusTrip trip = newTrip(30); // 75% refund tier
        lock(t, trip.getId(), "U3", "U4").andExpect(status().isOk());
        List<Map<String, Object>> px = two("U3", "U4");
        ResultActions q = quote(t, trip, px);
        BigDecimal base = dec(read(q, "$.baseAmount")), one = dec(read(q, "$.seatFares[0].amount"));
        BigDecimal off = one.multiply(new BigDecimal("0.5")).setScale(0, RoundingMode.DOWN);
        assertThat(bday(q)).isEqualByComparingTo(off); // one ticket, not both
        assertThat(dec(read(q, "$.totalAmount"))).isEqualByComparingTo(base.subtract(off));
        q.andExpect(jsonPath("$.birthdayLabel").value("Birthday discount")).andExpect(jsonPath("$.notes[0]").value("Happy birthday! Your birthday discount is applied."));

        long id = readLong(postJson("/api/bus/bookings", t, Map.of("tripId", trip.getId(), "passengers", px)).andExpect(status().isOk()), "$.id");
        // An unpaid booking already holds the gift: a second booking at the same time gets none
        BusTrip other = newTrip(40);
        lock(t, other.getId(), "U1").andExpect(status().isOk());
        List<Map<String, Object>> px1 = List.of(pax("U1", "Ravi", 35, "MALE"));
        assertThat(bday(quote(t, other, px1))).isZero();
        // Payment fails: the gift is free again
        BigDecimal used = settings.freshDecimal("bus.birthday.budget_used");
        sandbox(t, pay(t, id), false).andExpect(status().isOk());
        assertThat(settings.freshDecimal("bus.birthday.budget_used")).isEqualByComparingTo(used.subtract(off));
        assertThat(bday(quote(t, other, px1))).isPositive();

        lock(t, trip.getId(), "U3", "U4").andExpect(status().isOk());
        long id2 = readLong(postJson("/api/bus/bookings", t, Map.of("tripId", trip.getId(), "passengers", px)).andExpect(status().isOk()), "$.id");
        sandbox(t, pay(t, id2), true).andExpect(status().isOk());
        ResultActions b = booking(t, id2).andExpect(jsonPath("$.status").value("CONFIRMED"));
        assertThat(bday(b)).isEqualByComparingTo(off);
        BigDecimal p0 = dec(read(b, "$.passengers[0].paidAmount")), p1 = dec(read(b, "$.passengers[1].paidAmount"));
        assertThat(p0.add(p1)).isEqualByComparingTo(base.subtract(off));
        get("/api/bus/birthday-offer", t).andExpect(jsonPath("$.state").value("NONE"));

        // Resale: not for more than was paid
        long pid0 = readLong(b, "$.passengers[0].id"), pid1 = readLong(b, "$.passengers[1].id");
        postJson("/api/bus/resale", t, Map.of("passengerId", pid0, "askingPrice", one)).andExpect(status().is4xxClientError());

        // Cancel one, then the other: 75% of what was paid for each, never of the full fare
        BigDecimal r0 = p0.multiply(new BigDecimal("0.75")).setScale(2, RoundingMode.DOWN), r1 = p1.multiply(new BigDecimal("0.75")).setScale(2, RoundingMode.DOWN);
        assertThat(dec(read(postJson("/api/bus/bookings/" + id2 + "/cancel", t, Map.of("passengerIds", List.of(pid0), "reason", "x")).andExpect(status().isOk()), "$.totalRefund"))).isEqualByComparingTo(r0);
        assertThat(dec(read(postJson("/api/bus/bookings/" + id2 + "/cancel", t, Map.of("passengerIds", List.of(pid1), "reason", "x")).andExpect(status().isOk()), "$.totalRefund"))).isEqualByComparingTo(r1);
        assertThat(dec(read(booking(t, id2), "$.refundedAmount"))).isEqualByComparingTo(r0.add(r1));
        assertThat(bday(quote(t, other, px1))).isZero(); // the customer cancelled: used (default)
    }

    @Test
    void cancelledTripGivesEverythingBackAndTheOfferToo() throws Exception {
        String t = customer(bornToday);
        BusTrip trip = newTrip(30);
        long id = bookAndPay(t, trip.getId(), pax("U3", "Ravi", 35, "MALE"));
        BigDecimal total = dec(read(booking(t, id), "$.totalAmount"));
        assertThat(bday(booking(t, id))).isPositive();
        BigDecimal used = settings.freshDecimal("bus.birthday.budget_used");
        postJson("/api/operator/trips/" + trip.getId() + "/cancel", login(TestAccounts.OPERATOR_OWNER), Map.of("reason", "Breakdown")).andExpect(status().isOk());
        assertThat(dec(read(booking(t, id), "$.refundedAmount"))).isEqualByComparingTo(total);
        assertThat(settings.freshDecimal("bus.birthday.budget_used")).isEqualByComparingTo(used.subtract(bday(booking(t, id))));
        get("/api/bus/birthday-offer", t).andExpect(jsonPath("$.state").value("ACTIVE"));
        BusTrip next = newTrip(30);
        assertThat(bday(booking(t, bookAndPay(t, next.getId(), pax("U3", "Ravi", 35, "MALE"))))).isPositive();
    }

    @Test
    void adminSettingsDecideWhoWhenAndHowMuch() throws Exception {
        LocalDate otherDay = today.getDayOfMonth() == 1 ? bornToday.plusDays(1) : bornToday.withDayOfMonth(1);
        String t = customer(otherDay);
        BusTrip trip = newTrip(30);
        lock(t, trip.getId(), "U3", "U4").andExpect(status().isOk());
        List<Map<String, Object>> px = two("U3", "U4");
        assertThat(bday(quote(t, trip, px))).isZero(); // not the birthday
        set("bus.birthday.window", "MONTH");
        BigDecimal one = bday(quote(t, trip, px));
        assertThat(one).isPositive();
        set("bus.birthday.tickets", "2");
        assertThat(bday(quote(t, trip, px))).isEqualByComparingTo(one.multiply(BigDecimal.valueOf(2)));
        set("bus.birthday.max_discount", "120");
        assertThat(bday(quote(t, trip, px))).isEqualByComparingTo("240"); // per ticket
        assertThat((String) read(get("/api/public/app-config", null), "$.dateOfBirth.note")).isEqualTo("Get 50% off one bus ticket on your birthday (up to Rs 120).");
        set("bus.birthday.budget_total", settings.freshDecimal("bus.birthday.budget_used").add(new BigDecimal("70")).toPlainString());
        assertThat(bday(quote(t, trip, px))).isEqualByComparingTo("70"); // what is left of the budget
        set("bus.birthday.budget_total", "0");
        set("bus.birthday.min_days_after_dob", "1");
        assertThat(bday(quote(t, trip, px))).isZero(); // date of birth saved just now
        set("bus.birthday.min_days_after_dob", "0");
        set("bus.birthday.window", "DAY");
        // TRAVEL: the birthday is the day the bus leaves
        LocalDate travel = trip.getDepartureAt().atZone(PricingService.IST).toLocalDate();
        String t2 = customer(travel.minusYears(28));
        BusTrip trip2 = trip;
        lock(t2, trip2.getId(), "U7").andExpect(status().isOk());
        List<Map<String, Object>> px2 = List.of(pax("U7", "Sita", 28, "FEMALE"));
        assertThat(bday(quote(t2, trip2, px2))).isZero();
        set("bus.birthday.date_used", "TRAVEL");
        assertThat(bday(quote(t2, trip2, px2))).isPositive();
        set("bus.birthday.enabled", "false");
        assertThat(bday(quote(t2, trip2, px2))).isZero();
        get("/api/public/app-config", null).andExpect(jsonPath("$.dateOfBirth.note").doesNotExist()).andExpect(jsonPath("$.dateOfBirth.signup").value("OPTIONAL"));

        for (var bad : Map.of("bus.birthday.percent", "101", "bus.birthday.tickets", "0", "bus.birthday.window", "WEEK", "bus.birthday.date_used", "X",
                "bus.birthday.paid_by", "ME", "account.dob.signup", "MAYBE", "bus.birthday.max_discount", "-1", "bus.birthday.min_days_after_dob", "400").entrySet()) {
            assertThatThrownBy(() -> set(bad.getKey(), bad.getValue())).as(bad.getKey()).isInstanceOf(ApiException.class);
        }
    }

    @Test
    void twoBookingsAtTheSameMomentShareOneGift() throws Exception {
        String t = customer(bornToday);
        BusTrip a = newTrip(30), b = newTrip(31);
        lock(t, a.getId(), "U1").andExpect(status().isOk());
        lock(t, b.getId(), "U1").andExpect(status().isOk());
        ExecutorService ex = Executors.newFixedThreadPool(2);
        try {
            List<Callable<BigDecimal>> jobs = List.of(a, b).stream().<Callable<BigDecimal>>map(trip -> () -> bday(postJson("/api/bus/bookings", t,
                    Map.of("tripId", trip.getId(), "passengers", List.of(pax("U1", "Ravi", 35, "MALE")))).andExpect(status().isOk()))).toList();
            int gifts = 0;
            for (var f : ex.invokeAll(jobs)) if (f.get().signum() > 0) gifts++;
            assertThat(gifts).isEqualTo(1);
        } finally { ex.shutdownNow(); }
    }

    @Test
    void settlementPaysTheOperatorTheDiscountOnlyWhenRideBookingPays() throws Exception {
        BigDecimal[] net = new BigDecimal[2];
        String[] days = {"2019-03-05", "2019-03-06"}, who = {"PLATFORM", "OPERATOR"};
        for (int i = 0; i < 2; i++) {
            set("bus.birthday.paid_by", who[i]);
            String t = customer(bornToday);
            BusTrip trip = newTrip(30);
            long id = bookAndPay(t, trip.getId(), pax("U3", "Ravi", 35, "MALE"), pax("U4", "Kiran", 12, "MALE"));
            ResultActions b = booking(t, id);
            BigDecimal off = bday(b), total = dec(read(b, "$.totalAmount")), refund = dec(read(postJson("/api/bus/bookings/" + id + "/cancel", t,
                    Map.of("passengerIds", List.of(readLong(b, "$.passengers[0].id")), "reason", "x")).andExpect(status().isOk()), "$.totalRefund"));
            jdbc.update("update bus_trips set departure_at = ?::timestamptz where id = ?", days[i] + " 10:00+05:30", trip.getId());
            ResultActions st = postJson("/api/admin/bus/settlements", login(TestAccounts.SUPER_ADMIN), Map.of("operatorId", op1(), "from", days[i], "to", days[i])).andExpect(status().isOk());
            // One of two equal seats was refunded at 75%: a quarter of its half of the discount is still owed, plus the other half
            BigDecimal topup = i == 0 ? off.multiply(new BigDecimal("0.625")).setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
            assertThat(dec(read(st, "$.birthdayTopup"))).isCloseTo(topup, org.assertj.core.data.Offset.offset(new BigDecimal("0.01")));
            BigDecimal kept = total.subtract(refund).add(dec(read(st, "$.birthdayTopup")));
            net[i] = dec(read(st, "$.netAmount"));
            assertThat(net[i]).isEqualByComparingTo(kept.subtract(dec(read(st, "$.commissionAmount"))));
        }
        assertThat(net[0]).isGreaterThan(net[1]);
    }

    @Test
    void dateOfBirthIsLockedAfterSavingAndSupportCanCorrectIt() throws Exception {
        set("account.dob.signup", "REQUIRED");
        String p = phone();
        register(p, null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DOB_REQUIRED"));
        set("account.dob.signup", "OPTIONAL");
        jdbc.update("update otp_codes set created_at = created_at - interval '5 minutes' where phone = ?", p);
        String t = read(register(p, null).andExpect(status().isOk()), "$.accessToken");
        get("/api/bus/birthday-offer", t).andExpect(jsonPath("$.state").value("ADD_DOB"));

        putJson("/api/me", t, Map.of("dateOfBirth", today.minusYears(130).toString())).andExpect(status().isBadRequest());
        String dob = today.minusYears(25).minusDays(40).toString();
        putJson("/api/me", t, Map.of("dateOfBirth", dob)).andExpect(status().isOk()).andExpect(jsonPath("$.dateOfBirth").value(dob));
        putJson("/api/me", t, Map.of("dateOfBirth", dob, "fullName", "Same Date")).andExpect(status().isOk()); // the same date is fine
        putJson("/api/me", t, Map.of("dateOfBirth", bornToday.toString())).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DOB_LOCKED"));

        long uid = readLong(get("/api/me", t), "$.id");
        Map<String, Object> fix = Map.of("dateOfBirth", bornToday.toString(), "reason", "Checked ID");
        putJson("/api/admin/users/" + uid + "/date-of-birth", t, fix).andExpect(status().isForbidden());
        putJson("/api/admin/users/" + uid + "/date-of-birth", login(TestAccounts.CITY_ADMIN_HYD), fix).andExpect(status().isForbidden());
        putJson("/api/admin/users/" + uid + "/date-of-birth", login(TestAccounts.SUPPORT_ADMIN), Map.of("dateOfBirth", dob)).andExpect(status().isBadRequest());
        putJson("/api/admin/users/" + uid + "/date-of-birth", login(TestAccounts.SUPPORT_ADMIN), fix).andExpect(status().isOk())
                .andExpect(jsonPath("$.user.dateOfBirth").value(bornToday.toString()));
        get("/api/bus/birthday-offer", t).andExpect(jsonPath("$.state").value("ACTIVE"));

        set("account.dob.signup", "OFF"); // not asked: a value from an app is ignored
        register(phone(), bornToday).andExpect(status().isOk()).andExpect(jsonPath("$.user.dateOfBirth").doesNotExist());
    }
}
