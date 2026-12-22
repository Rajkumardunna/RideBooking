package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.BookingPassenger;
import com.ridebokking.bus.domain.BusBooking;
import com.ridebokking.bus.domain.BusTrip;
import com.ridebokking.bus.repo.BusRepositories.BookingRepository;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.user.User;
import com.ridebokking.user.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Birthday offer on bus tickets: a % off a set number of tickets (one by default) for each birthday. Every value and
 * text comes from Admin > Settings (category BIRTHDAY); the offer is OFF by default. The discount is spread over the
 * booking's seats like every other discount, so refunds are always worked out on what was really paid.
 */
@Component
public class BirthdayOffer {

    public static final String PLATFORM = "PLATFORM", OPERATOR = "OPERATOR";
    private static final String BUDGET_USED = "bus.birthday.budget_used";

    /** What one booking gets. year = the birthday it belongs to; amount zero = no discount. */
    public record Gift(BigDecimal amount, int tickets, Integer year, String note) {
        static final Gift NONE = new Gift(BigDecimal.ZERO.setScale(2), 0, null, null);
        public boolean given() { return amount.signum() > 0; }
    }

    /** Home page card. state: NONE, ADD_DOB (no date of birth saved yet) or ACTIVE (can be used now). */
    public record Card(String state, String title, String text) {}

    private final SettingsService settings;
    private final UserRepository users;
    private final BookingRepository bookings;

    public BirthdayOffer(SettingsService settings, UserRepository users, BookingRepository bookings) {
        this.settings = settings;
        this.users = users;
        this.bookings = bookings;
    }

    public boolean enabled() { return settings.getBool("bus.birthday.enabled", false); }

    public String label() { return settings.getString("bus.birthday.label", "Birthday discount"); }

    public String paidBy() { return settings.getString("bus.birthday.paid_by", PLATFORM); }

    /**
     * The discount for these seat fares. remaining = what is left to pay for the seats after offers.
     * booking = true while a booking is made: the customer's other bookings (and the budget) wait until it is saved, so
     * two bookings at the same moment cannot both take the same gift.
     */
    public Gift gift(Long userId, BusTrip trip, List<BigDecimal> seatFares, BigDecimal remaining, boolean booking) {
        if (!enabled()) return Gift.NONE;
        User u = users.findById(userId).orElse(null);
        LocalDate day = "TRAVEL".equals(settings.getString("bus.birthday.date_used", "BOOKING"))
                ? trip.getDepartureAt().atZone(PricingService.IST).toLocalDate() : LocalDate.now(PricingService.IST);
        int left = ticketsLeft(u, day);
        if (left > 0 && booking) {
            users.lockById(userId);
            left = ticketsLeft(u, day);
        }
        if (left <= 0) return Gift.NONE;
        BigDecimal percent = percent(), max = max();
        List<BigDecimal> best = seatFares.stream().sorted(Comparator.reverseOrder()).limit(left).toList();
        BigDecimal d = BigDecimal.ZERO;
        for (BigDecimal fare : best) {
            BigDecimal one = fare.multiply(percent).divide(BigDecimal.valueOf(100), 0, RoundingMode.DOWN);
            d = d.add(max.signum() > 0 ? one.min(max) : one);
        }
        if (budgetTotal().signum() > 0) {
            BigDecimal used = booking ? settings.lockedDecimal(BUDGET_USED) : settings.freshDecimal(BUDGET_USED);
            d = d.min(budgetTotal().subtract(used).max(BigDecimal.ZERO));
        }
        // A booking is never free: at least Rs 1 stays, so there is always a payment to confirm it.
        d = d.min(remaining.subtract(BigDecimal.ONE).max(BigDecimal.ZERO)).setScale(2, RoundingMode.DOWN);
        if (d.signum() <= 0) return Gift.NONE;
        return new Gift(d, best.size(), day.getYear(), text("bus.birthday.fare_note", u, best.size()));
    }

    /** Tickets this customer can still get on that day (0 when it is not their birthday). */
    private int ticketsLeft(User u, LocalDate day) {
        if (u == null || u.getDateOfBirth() == null) return 0;
        boolean month = "MONTH".equals(settings.getString("bus.birthday.window", "DAY"));
        if (month ? u.getDateOfBirth().getMonth() != day.getMonth() : !isBirthday(u.getDateOfBirth(), day)) return 0;
        int wait = settings.getInt("bus.birthday.min_days_after_dob", 0);
        if (wait > 0 && u.getDateOfBirthSetAt() != null && u.getDateOfBirthSetAt().plus(Duration.ofDays(wait)).isAfter(Instant.now())) return 0;
        return settings.getInt("bus.birthday.tickets", 1) - (int) bookings.birthdayTicketsUsed(u.getId(), day.getYear());
    }

    /** People born on 29 February have their birthday on 28 February in other years. */
    static boolean isBirthday(LocalDate dob, LocalDate day) { return dob.withYear(day.getYear()).equals(day); }

    /** Notes the gift on a new booking and takes it from the budget. */
    public void apply(BusBooking b, Gift g) {
        b.setBirthdayDiscount(g.amount());
        if (!g.given()) return;
        b.setBirthdayTickets(g.tickets());
        b.setBirthdayYear(g.year());
        b.setBirthdayPaidBy(paidBy());
        settings.addSystemAmount(BUDGET_USED, g.amount());
    }

    /** The unpaid booking ended: its gift goes back to the budget (and the customer, since only live bookings count). */
    public void release(BusBooking b) {
        if (b.getBirthdayDiscount().signum() <= 0 || b.getBirthdayTickets() == 0) return;
        b.setBirthdayTickets(0);
        settings.addSystemAmount(BUDGET_USED, b.getBirthdayDiscount().negate());
    }

    /** All tickets of a paid booking are cancelled: Admin settings say whether the gift can be used again. */
    public void onFullyCancelled(BusBooking b, ConvenienceFees.CancelKind kind) {
        boolean back = switch (kind) {
            case CUSTOMER -> settings.getBool("bus.birthday.return_on_customer_cancel", false);
            case ADMIN -> settings.getBool("bus.birthday.return_on_admin_cancel", true);
            case TRIP -> settings.getBool("bus.birthday.return_on_trip_cancel", true);
        };
        if (back) release(b);
    }

    /** The part RideBooking still pays the operator for a ticket refunded at pct %. */
    static BigDecimal topupAfterRefund(BookingPassenger p, int pct) {
        return p.getBirthdayTopup().multiply(BigDecimal.valueOf(100 - pct)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }

    // ------------------------------------------------------------------ texts

    public Card card(Long userId) {
        Card none = new Card("NONE", null, null);
        User u = enabled() ? users.findById(userId).orElse(null) : null;
        if (u == null) return none;
        String state = u.getDateOfBirth() == null ? "ADD_DOB" : ticketsLeft(u, LocalDate.now(PricingService.IST)) > 0 ? "ACTIVE" : "NONE";
        if ("NONE".equals(state)) return none;
        String key = "ACTIVE".equals(state) ? "bus.birthday.banner_" : "bus.birthday.add_dob_";
        int tickets = settings.getInt("bus.birthday.tickets", 1);
        String title = text(key + "title", u, tickets);
        return title == null ? none : new Card(state, title, text(key + "text", u, tickets));
    }

    /** For app-config: what the sign-up and profile screens need to know about the date of birth. */
    public Map<String, Object> publicConfig() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("signup", settings.getString("account.dob.signup", "OPTIONAL"));
        m.put("locked", settings.getBool("account.dob.locked", true));
        String locked = text("account.dob.locked_note", null, 0);
        if (locked != null) m.put("lockedNote", locked);
        String note = enabled() ? text("bus.birthday.signup_note", null, settings.getInt("bus.birthday.tickets", 1)) : null;
        if (note != null) m.put("note", note);
        return m;
    }

    /** A text from Settings with its {words} filled in; null when Super Admin set it to "-". */
    private String text(String key, User u, int tickets) {
        String t = settings.getString(key, "-").trim();
        if (t.isEmpty() || "-".equals(t)) return null;
        String upTo = max().signum() > 0 ? " (up to Rs " + max().stripTrailingZeros().toPlainString() + ")" : "";
        return t.replace("{percent}", percent().stripTrailingZeros().toPlainString()).replace("{upto}", upTo)
                .replace("{tickets}", String.valueOf(tickets)).replace("{name}", u == null ? "" : u.getFullName().trim().split("\\s+")[0]);
    }

    private BigDecimal percent() { return settings.getDecimal("bus.birthday.percent", BigDecimal.valueOf(50)); }
    private BigDecimal max() { return settings.getDecimal("bus.birthday.max_discount", BigDecimal.valueOf(300)); }
    private BigDecimal budgetTotal() { return settings.getDecimal("bus.birthday.budget_total", BigDecimal.ZERO); }
}
