package com.ridebokking.testdata;

import com.ridebokking.bus.domain.*;
import com.ridebokking.bus.repo.BusRepositories.CorporateAccountRepository;
import com.ridebokking.bus.repo.BusRepositories.CorporateMemberRepository;
import com.ridebokking.bus.repo.BusRepositories.StaffRepository;
import com.ridebokking.bus.service.*;
import com.ridebokking.geo.City;
import com.ridebokking.geo.GeoRepositories.CityRepository;
import com.ridebokking.payment.Payment;
import com.ridebokking.payment.PaymentService;
import com.ridebokking.user.User;
import com.ridebokking.user.UserRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * TESTING ONLY: BookTheBus sample data. Two operators (owners 9000000010 and 9000000012), boarding
 * staff 9000000011, sleeper and seater buses, five routes with trips for the next 30 days, offers,
 * cancellation tiers, a corporate account and sample bookings for 9000000020 / 9000000021.
 * Runs only once (skips when operator 1 already exists). Never runs in production.
 */
@Component
@Profile("testing")
@Order(20)
public class BusTestDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BusTestDataSeeder.class);

    private final UserRepository users;
    private final CityRepository cities;
    private final StaffRepository staff;
    private final OperatorService operators;
    private final InventoryService inventory;
    private final PricingService pricing;
    private final OfferService offers;
    private final SeatLockService seatLocks;
    private final BookingService bookings;
    private final PaymentService payments;
    private final CorporateAccountRepository corpAccounts;
    private final CorporateMemberRepository corpMembers;

    public BusTestDataSeeder(UserRepository users, CityRepository cities, StaffRepository staff, OperatorService operators,
                             InventoryService inventory, PricingService pricing, OfferService offers, SeatLockService seatLocks,
                             BookingService bookings, PaymentService payments, CorporateAccountRepository corpAccounts,
                             CorporateMemberRepository corpMembers) {
        this.users = users;
        this.cities = cities;
        this.staff = staff;
        this.operators = operators;
        this.inventory = inventory;
        this.pricing = pricing;
        this.offers = offers;
        this.seatLocks = seatLocks;
        this.bookings = bookings;
        this.payments = payments;
        this.corpAccounts = corpAccounts;
        this.corpMembers = corpMembers;
    }

    /** No outer transaction on purpose: each service call commits on its own, so one failed sample cannot undo the rest. */
    @Override
    public void run(ApplicationArguments args) {
        User owner1 = users.findByPhone(TestAccounts.OPERATOR_OWNER).orElse(null);
        User owner2 = users.findByPhone(TestAccounts.OPERATOR2_OWNER).orElse(null);
        User boarding = users.findByPhone(TestAccounts.OPERATOR_BOARDING).orElse(null);
        User admin = users.findByPhone(TestAccounts.SUPER_ADMIN).orElse(null);
        if (owner1 == null || owner2 == null || boarding == null || admin == null) {
            log.warn("BookTheBus test data skipped: core test accounts are missing");
            return;
        }
        if (!staff.findByUserIdAndActiveTrue(owner1.getId()).isEmpty()) return; // already seeded
        Long a = admin.getId();
        Long hyd = cities.findByCodeIgnoreCase("HYD").map(City::getId).orElse(null);
        Long vja = cities.findByCodeIgnoreCase("VJA").map(City::getId).orElse(hyd);

        BusOperator op1 = operators.register(owner1.getId(), new OperatorService.RegisterRequest("Sri Krishna Travels (TEST)",
                "Sri Krishna Travels Test Pvt Ltd", "9000000010", null, "36TESTG0001Z1", true, hyd));
        BusOperator op2 = operators.register(owner2.getId(), new OperatorService.RegisterRequest("Coastal Express (TEST)",
                "Coastal Express Test LLP", "9000000012", null, "37TESTG0002Z2", false, vja));
        OperatorStaff bs = new OperatorStaff();
        bs.setOperatorId(op1.getId());
        bs.setUserId(boarding.getId());
        bs.setStaffRole(OperatorStaff.BOARDING_STAFF);
        staff.save(bs);
        operators.setStatus(op1.getId(), BusOperator.APPROVED, "Testing data", a);
        operators.setStatus(op2.getId(), BusOperator.APPROVED, "Testing data", a);

        Long sleeper1 = inventory.createLayout(op1.getId(), sleeperLayout(), a).layout().getId();
        Long seater1 = inventory.createLayout(op1.getId(), seaterLayout(), a).layout().getId();
        Long sleeper2 = inventory.createLayout(op2.getId(), sleeperLayout(), a).layout().getId();
        Long seater2 = inventory.createLayout(op2.getId(), seaterLayout(), a).layout().getId();

        List<String> full = List.of("WIFI", "CHARGING", "WATER", "BLANKET", "READING_LIGHT", "AC");
        Bus b1 = inventory.saveBus(op1.getId(), null, new InventoryService.BusRequest("TS09TEST0001", "Krishna AC Sleeper", true, "SLEEPER", sleeper1, full, true, true), a);
        Bus b2 = inventory.saveBus(op1.getId(), null, new InventoryService.BusRequest("TS09TEST0002", "Krishna AC Seater", true, "SEATER", seater1, List.of("CHARGING", "WATER", "AC"), true, true), a);
        Bus b3 = inventory.saveBus(op1.getId(), null, new InventoryService.BusRequest("TS09TEST0003", "Krishna Night Sleeper", true, "SLEEPER", sleeper1, full, false, true), a);
        Bus b4 = inventory.saveBus(op2.getId(), null, new InventoryService.BusRequest("AP16TEST0004", "Coastal Non-AC Seater", false, "SEATER", seater2, List.of("WATER"), false, true), a);
        Bus b5 = inventory.saveBus(op2.getId(), null, new InventoryService.BusRequest("AP16TEST0005", "Coastal AC Sleeper", true, "SLEEPER", sleeper2, full, true, true), a);

        BusRoute hydVja = route(op1.getId(), "HYD", "VJA", 275, 330, a,
                stop("Ameerpet", 17.4375, 78.4483, "BOARDING", 0), stop("LB Nagar", 17.3457, 78.5522, "BOARDING", 30),
                stop("Benz Circle", 16.4995, 80.6560, "DROPPING", 320), stop("Vijayawada Bus Stand", 16.5087, 80.6186, "DROPPING", 330));
        BusRoute hydBlr = route(op1.getId(), "HYD", "BLR", 570, 600, a,
                stop("Kukatpally", 17.4849, 78.4138, "BOARDING", 0), stop("Mehdipatnam", 17.3959, 78.4312, "BOARDING", 25),
                stop("Hebbal", 13.0358, 77.5970, "DROPPING", 570), stop("Majestic", 12.9767, 77.5713, "DROPPING", 600));
        BusRoute hydTpty = route(op1.getId(), "HYD", "TPTY", 560, 660, a,
                stop("Dilsukhnagar", 17.3688, 78.5247, "BOARDING", 0),
                stop("Tirupati Bus Stand", 13.6288, 79.4192, "DROPPING", 660));
        BusRoute vjaVskp = route(op2.getId(), "VJA", "VSKP", 350, 420, a,
                stop("Benz Circle", 16.4995, 80.6560, "BOARDING", 0), stop("Vijayawada Bus Stand", 16.5087, 80.6186, "BOARDING", 15),
                stop("Dwaraka Bus Station", 17.7262, 83.3016, "DROPPING", 420));
        BusRoute maaBlr = route(op2.getId(), "MAA", "BLR", 350, 390, a,
                stop("Koyambedu", 13.0694, 80.1948, "BOARDING", 0),
                stop("Silk Board", 12.9177, 77.6238, "DROPPING", 380), stop("Majestic", 12.9767, 77.5713, "DROPPING", 390));

        int trips = 0;
        LocalDate today = LocalDate.now(PricingService.IST);
        for (int d = 1; d <= 30; d++) {
            LocalDate day = today.plusDays(d);
            trips += trip(op1.getId(), hydVja, b1, day, LocalTime.of(22, 0), "950", a);
            trips += trip(op1.getId(), hydVja, b2, day, LocalTime.of(7, 0), "650", a);
            trips += trip(op1.getId(), hydBlr, b3, day, LocalTime.of(20, 30), "1450", a);
            trips += trip(op2.getId(), vjaVskp, b4, day, LocalTime.of(6, 30), "550", a);
            trips += trip(op2.getId(), maaBlr, b5, day, LocalTime.of(23, 0), "800", a);
            if (d % 2 == 0) trips += trip(op1.getId(), hydTpty, b2, day, LocalTime.of(14, 30), "1100", a);
        }

        // Weekend pricing for operator 1 (inside Admin limits) and own cancellation tiers for operator 2.
        pricing.save(new PricingRule(), new PricingService.RuleRequest("Weekend demand", "WEEKEND", null, null, new BigDecimal("1.10"),
                null, null, null, null, true), op1.getId(), a);
        inventory.setTiers(op2.getId(), List.of(new InventoryService.Tier(24, 80), new InventoryService.Tier(6, 50), new InventoryService.Tier(0, 0)),
                a, "Testing data");

        Instant from = Instant.now().minus(1, ChronoUnit.DAYS);
        Instant to = Instant.now().plus(365, ChronoUnit.DAYS);
        offers.save(null, new OfferService.OfferRequest("FIRST10", "10% off your first bus ticket", "Up to Rs 150 off", "FIRST_BOOKING", "PERCENT",
                new BigDecimal("10"), new BigDecimal("150"), BigDecimal.ZERO, 1, null, null, from, to, null, 1, false, true, "Testing data"), a);
        offers.save(null, new OfferService.OfferRequest("FAMILY", "Family offer", "Rs 200 off for 4 or more travellers", "FAMILY", "FLAT",
                new BigDecimal("200"), null, new BigDecimal("1000"), 4, null, null, from, to, null, 3, false, true, "Testing data"), a);
        offers.save(null, new OfferService.OfferRequest("KRISHNA50", "Rs 50 off on Sri Krishna Travels", null, "OPERATOR", "FLAT",
                new BigDecimal("50"), null, new BigDecimal("500"), 1, null, op1.getId(), from, to, 1000, 5, false, true, "Testing data"), a);
        offers.save(null, new OfferService.OfferRequest("CASHBACK5", "5% back as loyalty points", null, "PROMO", "PERCENT",
                new BigDecimal("5"), new BigDecimal("100"), BigDecimal.ZERO, 1, null, null, from, to, null, 2, true, true, "Testing data"), a);
        offers.save(null, new OfferService.OfferRequest("FESTIVE15", "Festival offer", "15% off up to Rs 250", "FESTIVAL", "PERCENT",
                new BigDecimal("15"), new BigDecimal("250"), new BigDecimal("500"), 1, null, null, from, to, 500, 1, false, true, "Testing data"), a);

        users.findByPhone(TestAccounts.CUSTOMER_3).ifPresent(u -> {
            CorporateAccount ca = new CorporateAccount();
            ca.setName("Test Corp Pvt Ltd (TEST)");
            ca.setGstNumber("36TESTC0003Z3");
            ca.setDiscountPercent(new BigDecimal("5.00"));
            corpAccounts.save(ca);
            CorporateMember m = new CorporateMember();
            m.setAccountId(ca.getId());
            m.setUserId(u.getId());
            m.setMemberRole("ADMIN");
            corpMembers.save(m);
        });

        int sample = 0;
        sample += sampleBooking(TestAccounts.CUSTOMER_MALE, hydVja, b1, today.plusDays(10), List.of(
                new BookingService.PassengerInput("L5", "Ravi (TEST)", 35, "MALE", null, true, null, false),
                new BookingService.PassengerInput("L6", "Sita (TEST)", 33, "FEMALE", null, false, null, false)));
        sample += sampleBooking(TestAccounts.CUSTOMER_FEMALE, vjaVskp, b4, today.plusDays(5), List.of(
                new BookingService.PassengerInput("3", "Lakshmi (TEST)", 29, "FEMALE", null, false, null, false)));
        log.info("BookTheBus testing data ready: 2 operators, 5 buses, 5 routes, {} trips, 5 offers, {} sample bookings. NOT for production.", trips, sample);
    }

    private int trip(Long op, BusRoute r, Bus b, LocalDate day, LocalTime time, String fare, Long actor) {
        try {
            inventory.createTripInternal(op, r.getId(), b.getId(), day.atTime(time).atZone(PricingService.IST).toInstant(), new BigDecimal(fare), actor);
            return 1;
        } catch (RuntimeException e) {
            return 0; // e.g. bus still on the previous long trip
        }
    }

    private int sampleBooking(String phone, BusRoute route, Bus bus, LocalDate day, List<BookingService.PassengerInput> pax) {
        try {
            User u = users.findByPhone(phone).orElseThrow();
            Long tripId = inventory.operatorTrips(bus.getOperatorId(), day, day).stream()
                    .filter(t -> t.getBusId().equals(bus.getId()) && t.getRouteId().equals(route.getId())).findFirst().orElseThrow().getId();
            seatLocks.lock(u.getId(), tripId, pax.stream().map(BookingService.PassengerInput::seatNumber).toList());
            BookingService.BookingView b = bookings.create(u.getId(), new BookingService.BookingRequest(tripId, pax, null, null, null, false, null, null, null, false));
            Payment p = bookings.pay(u.getId(), b.id(), "UPI", "seed-bus-" + b.bookingRef());
            payments.verifyAndComplete(p.getPaymentRef(), "sbx_pay_seed_" + b.bookingRef(), "SANDBOX-OK", null);
            return 1;
        } catch (RuntimeException e) {
            log.warn("Sample bus booking for {} not created: {}", phone, e.getMessage());
            return 0;
        }
    }

    private BusRoute route(Long op, String from, String to, int km, int minutes, Long actor, InventoryService.StopSpec... stops) {
        City f = cities.findByCodeIgnoreCase(from).orElseThrow();
        City t = cities.findByCodeIgnoreCase(to).orElseThrow();
        return inventory.createRoute(op, new InventoryService.RouteRequest(f.getId(), t.getId(), km, minutes, List.of(stops)), actor).route();
    }

    private static InventoryService.StopSpec stop(String name, double lat, double lng, String type, int min) {
        return new InventoryService.StopSpec(null, name, name, lat, lng, type, min);
    }

    /** 2+1 sleeper, two decks: L1-L15 and U1-U15. L1 and L2 are ladies seats. */
    static InventoryService.LayoutRequest sleeperLayout() {
        List<InventoryService.SeatSpec> s = new ArrayList<>();
        for (String deck : List.of("LOWER", "UPPER")) {
            String p = deck.equals("LOWER") ? "L" : "U";
            int n = 1;
            for (int row = 1; row <= 5; row++) {
                for (int col : new int[]{1, 3, 4}) {
                    String pos = col == 3 ? "AISLE" : "WINDOW";
                    s.add(new InventoryService.SeatSpec(p + n, deck, row, col, "SLEEPER", pos, deck.equals("LOWER") && n <= 2));
                    n++;
                }
            }
        }
        return new InventoryService.LayoutRequest("2+1 Sleeper (30 berths)", s);
    }

    /** 2+2 seater, 10 rows: seats 1-40. Seats 1 and 2 are ladies seats. */
    static InventoryService.LayoutRequest seaterLayout() {
        List<InventoryService.SeatSpec> s = new ArrayList<>();
        int n = 1;
        for (int row = 1; row <= 10; row++) {
            for (int col : new int[]{1, 2, 4, 5}) {
                String pos = (col == 1 || col == 5) ? "WINDOW" : "AISLE";
                s.add(new InventoryService.SeatSpec(String.valueOf(n), "LOWER", row, col, "SEATER", pos, n <= 2));
                n++;
            }
        }
        return new InventoryService.LayoutRequest("2+2 Seater (40 seats)", s);
    }
}
