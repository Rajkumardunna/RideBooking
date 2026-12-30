package com.ridebokking.launch;

import com.ridebokking.bus.domain.Bus;
import com.ridebokking.bus.domain.BusOperator;
import com.ridebokking.bus.repo.BusRepositories.BusRepository;
import com.ridebokking.bus.repo.BusRepositories.OperatorRepository;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.driver.Vehicle;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Launch offer: the first N drivers get free subscription months (by vehicle type), the first N buses (or bus companies) pay
 * no monthly fee (and no commission, if one is set) for some months. Also the "Customer booking" switch and the words of the sign-up page shown while it is off.
 * Every number, text and picture is a setting (category LAUNCH, Admin > Launch offer). A spot once given stays given,
 * also when the offer is changed or turned off later.
 */
@Service
public class LaunchOffers {

    public static final String DRIVER = "DRIVER", BUS = "BUS", OPERATOR = "OPERATOR";
    public static final String BOOKING_SWITCH = "customer.booking.enabled";
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final List<String> TEXTS = List.of("launch.page.title", "launch.page.text", "launch.booking_closed",
            "launch.driver.offer", "launch.driver.price", "launch.driver.text", "launch.bus.offer", "launch.bus.price", "launch.bus.text",
            "launch.spots_left", "launch.counts.text", "launch.counts.rejected", "localride.first_ride_free.text", "localride.first_ride_free.driver_text");
    /** Monthly fee per bus (0 = none). */
    public static final String BUS_FEE = "bus.subscription.monthly_fee";
    private static final Map<String, List<String>> WHO = Map.of( // [counted by bus, counted by company]
            "en", List.of("buses", "bus companies"), "te", List.of("బస్సులకు", "బస్ కంపెనీలకు"), "hi", List.of("बसों", "बस कंपनियों"));

    private final SettingsService settings;
    private final JdbcTemplate jdbc;
    private final BusRepository buses;
    private final OperatorRepository operators;
    private final AuditService audit;

    public LaunchOffers(SettingsService settings, JdbcTemplate jdbc, BusRepository buses, OperatorRepository operators, AuditService audit) {
        this.settings = settings;
        this.jdbc = jdbc;
        this.buses = buses;
        this.operators = operators;
        this.audit = audit;
    }

    /** One of the offer's text settings, in any language (validated by SettingsService). */
    public static boolean isText(String key) { return TEXTS.contains(key.replaceFirst("\\.(te|hi)$", "")); }

    public boolean customerBooking() { return settings.getBool(BOOKING_SWITCH, true); }

    // ---------------- giving spots ----------------

    /** True while the driver offer is on, has a spot left and this driver has not had it. */
    public boolean waitingForDriver(Long driverId) {
        return settings.getBool("launch.driver.enabled", true) && !has(DRIVER, driverId) && taken(DRIVER) < slots("driver");
    }

    /** Takes a spot for an approved driver. Returns the end of the free months, or empty when none is left. */
    @Transactional
    public Optional<Instant> takeDriverSpot(Long driverId, String vehicleType, Instant start) {
        return take("driver", DRIVER, driverId, null, start, driverMonths(vehicleType));
    }

    /** A bus operator was approved: its company, or each of its active buses, takes a spot. */
    @Transactional
    public void onOperatorApproved(BusOperator op) {
        if (OPERATOR.equals(busKind())) {
            take("bus", OPERATOR, op.getId(), op.getId(), Instant.now(), busMonths());
        } else {
            buses.findByOperatorIdOrderByIdAsc(op.getId()).stream().filter(Bus::isActive)
                    .forEach(b -> take("bus", BUS, b.getId(), op.getId(), Instant.now(), busMonths()));
        }
    }

    /** A new bus of an approved operator takes a spot (when spots are counted by bus). */
    @Transactional
    public void onBusAdded(Bus b) {
        if (!b.isActive() || !BUS.equals(busKind())) return;
        if (operators.findById(b.getOperatorId()).map(o -> BusOperator.APPROVED.equals(o.getStatus())).orElse(false)) {
            take("bus", BUS, b.getId(), b.getOperatorId(), Instant.now(), busMonths());
        }
    }

    private Optional<Instant> take(String offer, String kind, Long subjectId, Long operatorId, Instant start, int months) {
        if (!settings.getBool("launch." + offer + ".enabled", true)) return Optional.empty();
        // Locks the setting row, so two approvals at the same moment cannot both take the last spot.
        int slots = settings.lockedDecimal("launch." + offer + ".slots").intValue();
        if (has(kind, subjectId) || taken(kind) >= slots) return Optional.empty();
        Instant end = start.atZone(IST).plusMonths(months).toInstant();
        jdbc.update("insert into launch_offer_grants (kind, subject_id, operator_id, start_at, end_at) values (?, ?, ?, ?, ?)",
                kind, subjectId, operatorId, Timestamp.from(start), Timestamp.from(end));
        audit.record(null, "LAUNCH_OFFER_GIVEN", kind, subjectId, null, "free until " + end.atZone(IST).toLocalDate(), null);
        return Optional.of(end);
    }

    private boolean has(String kind, Long subjectId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from launch_offer_grants where kind = ? and subject_id = ?)",
                Boolean.class, kind, subjectId));
    }

    private int taken(String kind) {
        Integer n = jdbc.queryForObject("select count(*) from launch_offer_grants where kind = ?", Integer.class, kind);
        return n == null ? 0 : n;
    }

    private int slots(String offer) { return Math.max(0, settings.getInt("launch." + offer + ".slots", 0)); }

    private int driverMonths(String vehicleType) { return Math.max(1, settings.getInt("launch.driver.months." + vehicleType.toLowerCase(), 1)); }

    private int busMonths() { return Math.max(1, settings.getInt("launch.bus.months", 1)); }

    private String busKind() { return OPERATOR.equals(settings.getString("launch.bus.count_by", BUS)) ? OPERATOR : BUS; }

    // ---------------- what people see ----------------

    /** For the app, website and operator portal. Texts come per language with the numbers already filled in. */
    public Map<String, Object> publicConfig() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("title", texts("launch.page.title", Map.of()));
        m.put("text", texts("launch.page.text", Map.of()));
        m.put("driver", card("driver", DRIVER));
        m.put("bus", card("bus", busKind()));
        return m;
    }

    private Map<String, Object> card(String offer, String kind) {
        int left = Math.max(0, slots(offer) - taken(kind));
        boolean open = settings.getBool("launch." + offer + ".enabled", true) && left > 0;
        Map<String, String> numbers = new LinkedHashMap<>(Map.of("slots", String.valueOf(slots(offer)), "left", String.valueOf(left)));
        if (DRIVER.equals(kind)) offer(kind).months().forEach((type, n) -> numbers.put(type.toLowerCase(), String.valueOf(n)));
        else numbers.put("months", String.valueOf(busMonths()));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("open", open); // false: only the sign-up shows, no offer
        m.put("text", texts("launch." + offer + ".text", numbers));
        Map<String, String> prices = prices(kind);
        if (!prices.isEmpty()) m.put("price", texts("launch." + offer + ".price", prices));
        if (settings.getBool("launch.counts.enabled", true)) m.put("counts", countsText(counts(kind)));
        if (open) {
            m.put("left", left);
            m.put("offer", texts("launch." + offer + ".offer", numbers));
            m.put("spotsLeft", texts("launch.spots_left", numbers));
        }
        String image = settings.getString("launch." + offer + ".image", "-");
        if (!"-".equals(image)) m.put("image", image);
        return m;
    }

    /** Monthly prices for the price line, by the word in curly brackets. Empty when a price is missing, so no wrong line shows. */
    private Map<String, String> prices(String kind) {
        Map<String, String> out = new LinkedHashMap<>();
        if (DRIVER.equals(kind)) {
            driverPrices().forEach((type, amount) -> out.put(type.toLowerCase(), rupees(amount)));
            return out.size() == Vehicle.LOCAL_TYPES.size() ? out : Map.of();
        }
        BigDecimal fee = settings.getDecimal(BUS_FEE, BigDecimal.ZERO);
        return fee.signum() > 0 ? Map.of("price", rupees(fee)) : Map.of();
    }

    /** The cheapest active monthly plan of each vehicle type (Admin > Subscriptions). */
    private Map<String, BigDecimal> driverPrices() {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        jdbc.query("select vehicle_type, min(amount) amount from subscription_plans where active and duration_days between 28 and 31 group by vehicle_type order by 2",
                r -> { out.put(r.getString("vehicle_type"), r.getBigDecimal("amount")); });
        return out;
    }

    public static String rupees(BigDecimal v) {
        BigDecimal x = v.stripTrailingZeros();
        return x.scale() <= 0 ? x.toPlainString() : v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /** registered = everyone who signed up; pending = papers not finished or waiting for approval. */
    public record Counts(int registered, int pending, int rejected) {}

    private Counts counts(String kind) {
        return jdbc.queryForObject("select count(*) a, count(*) filter (where status in ('DRAFT','PENDING','MORE_INFO')) p, "
                + "count(*) filter (where status = 'REJECTED') r from " + (DRIVER.equals(kind) ? "driver_profiles" : "bus_operators"),
                (r, i) -> new Counts(r.getInt("a"), r.getInt("p"), r.getInt("r")));
    }

    private Map<String, String> countsText(Counts c) {
        Map<String, String> numbers = Map.of("registered", String.valueOf(c.registered()), "pending", String.valueOf(c.pending()),
                "rejected", String.valueOf(c.rejected()));
        Map<String, String> out = texts("launch.counts.text", numbers);
        if (settings.getBool("launch.counts.rejected_enabled", true)) {
            Map<String, String> rejected = texts("launch.counts.rejected", numbers);
            out.replaceAll((lang, v) -> v + " · " + rejected.getOrDefault(lang, rejected.getOrDefault("en", "")));
        }
        return out;
    }

    /** {en: ..., te: ..., hi: ...}; a language set to "-" is left out and the apps show English. */
    public Map<String, String> texts(String key, Map<String, String> numbers) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String lang : List.of("en", "te", "hi")) {
            String v = settings.getString("en".equals(lang) ? key : key + "." + lang, "-");
            if ("-".equals(v)) continue;
            v = v.replace("{who}", WHO.get(lang).get(OPERATOR.equals(busKind()) ? 1 : 0));
            for (Map.Entry<String, String> e : numbers.entrySet()) v = v.replace("{" + e.getKey() + "}", e.getValue());
            out.put(lang, v);
        }
        return out;
    }

    /** "Customer booking is not open yet." in the language the app asked for. */
    public String closedMessage(String language) {
        Map<String, String> t = texts("launch.booking_closed", Map.of());
        String lang = language == null || language.length() < 2 ? "en" : language.substring(0, 2).toLowerCase();
        return t.getOrDefault(lang, t.getOrDefault("en", "Customer booking is not open yet."));
    }

    // ---------------- lists ----------------

    public record GrantRow(Long id, String kind, Long subjectId, String name, String operatorName, Instant startAt, Instant endAt) {}

    public record OfferStatus(boolean enabled, int slots, int taken, int left, Map<String, Integer> months,
                              Map<String, BigDecimal> prices, Counts counts) {}

    public record Status(boolean customerBooking, OfferStatus driver, OfferStatus bus, String busCountBy, List<GrantRow> latest) {}

    public Status status() { return new Status(customerBooking(), offer(DRIVER), offer(busKind()), busKind(), grants(null)); }

    private OfferStatus offer(String kind) {
        boolean driver = DRIVER.equals(kind);
        String offer = driver ? "driver" : "bus";
        Map<String, Integer> months = new LinkedHashMap<>();
        if (driver) for (String type : List.of("BIKE", "AUTO", "CAB")) months.put(type, driverMonths(type));
        else months.put(BUS, busMonths());
        int taken = taken(kind);
        return new OfferStatus(settings.getBool("launch." + offer + ".enabled", true), slots(offer), taken, Math.max(0, slots(offer) - taken), months,
                driver ? driverPrices() : Map.of(BUS, settings.getDecimal(BUS_FEE, BigDecimal.ZERO)), counts(kind));
    }

    /** Newest 100 spots given: all, or one operator's. */
    public List<GrantRow> grants(Long operatorId) {
        String sql = """
            select g.id, g.kind, g.subject_id, g.start_at, g.end_at, o.name operator_name, coalesce(u.full_name, b.registration_number, o.name) as name
            from launch_offer_grants g
            left join users u on g.kind = 'DRIVER' and u.id = g.subject_id
            left join buses b on g.kind = 'BUS' and b.id = g.subject_id
            left join bus_operators o on o.id = g.operator_id
            """ + (operatorId == null ? "" : "where g.operator_id = ? ") + "order by g.id desc limit 100";
        return jdbc.query(sql, (r, i) -> new GrantRow(r.getLong("id"), r.getString("kind"), r.getLong("subject_id"), r.getString("name"),
                r.getString("operator_name"), r.getTimestamp("start_at").toInstant(), r.getTimestamp("end_at").toInstant()),
                operatorId == null ? new Object[0] : new Object[] {operatorId});
    }
}
