package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.*;
import com.ridebokking.bus.repo.BusRepositories.*;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.Refs;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.geo.City;
import com.ridebokking.geo.GeoRepositories.CityRepository;
import com.ridebokking.notification.NotificationService;
import com.ridebokking.payment.Payment;
import com.ridebokking.payment.PaymentHandler;
import com.ridebokking.payment.PaymentService;
import com.ridebokking.user.User;
import com.ridebokking.user.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ticket booking: passengers → fare breakdown → booking (seats held) → payment → confirmation with
 * one ticket number and QR code per passenger. Implements the BUS_BOOKING payment handler.
 */
@Service
public class BookingService implements PaymentHandler {

    private static final Logger log = LoggerFactory.getLogger(BookingService.class);
    public static final String PURPOSE = "BUS_BOOKING";
    static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a").withZone(PricingService.IST);
    private static final Set<String> ASSISTANCE = Set.of("NONE", "SENIOR", "DISABILITY", "WHEELCHAIR");
    private static final Set<String> GENDERS = Set.of("MALE", "FEMALE", "OTHER");

    private final BookingRepository bookings;
    private final PassengerRepository passengers;
    private final TripRepository trips;
    private final TripSeatRepository seats;
    private final StopRepository stops;
    private final BusRepository buses;
    private final OperatorRepository operators;
    private final SavedPassengerRepository saved;
    private final CorporateMemberRepository corpMembers;
    private final CorporateAccountRepository corpAccounts;
    private final OfferUsageRepository offerUsages;
    private final OfferRepository offerRepo;
    private final OfferService offers;
    private final LoyaltyService loyalty;
    private final WaitlistService waitlist;
    private final PaymentService payments;
    private final SettingsService settings;
    private final NotificationService notifications;
    private final UserRepository users;
    private final CityRepository cities;
    private final ConvenienceFees fees;
    @org.springframework.beans.factory.annotation.Autowired
    private com.ridebokking.payment.PaymentRepositories.PaymentRepository paymentRepo;
    @org.springframework.beans.factory.annotation.Autowired
    private ResaleRepository resaleRepo;
    @org.springframework.beans.factory.annotation.Value("${rb.public.customer-web-url:}")
    private String customerWebUrl = "";

    public BookingService(BookingRepository bookings, PassengerRepository passengers, TripRepository trips, TripSeatRepository seats,
                          StopRepository stops, BusRepository buses, OperatorRepository operators, SavedPassengerRepository saved,
                          CorporateMemberRepository corpMembers, CorporateAccountRepository corpAccounts, OfferUsageRepository offerUsages,
                          OfferRepository offerRepo, OfferService offers, LoyaltyService loyalty, WaitlistService waitlist,
                          PaymentService payments, SettingsService settings, NotificationService notifications,
                          UserRepository users, CityRepository cities) {
        this.bookings = bookings;
        this.passengers = passengers;
        this.trips = trips;
        this.seats = seats;
        this.stops = stops;
        this.buses = buses;
        this.operators = operators;
        this.saved = saved;
        this.corpMembers = corpMembers;
        this.corpAccounts = corpAccounts;
        this.offerUsages = offerUsages;
        this.offerRepo = offerRepo;
        this.offers = offers;
        this.loyalty = loyalty;
        this.waitlist = waitlist;
        this.payments = payments;
        this.settings = settings;
        this.notifications = notifications;
        this.users = users;
        this.cities = cities;
        this.fees = new ConvenienceFees(settings);
    }

    // ------------------------------------------------------------------ requests / views

    public record PassengerInput(String seatNumber, String name, Integer age, String gender, String assistance,
                                 Boolean lowerBerthPref, Long savedPassengerId, Boolean saveForLater) {}

    public record BookingRequest(Long tripId, List<PassengerInput> passengers, Long boardingStopId, Long droppingStopId,
                                 String offerCode, Boolean useLoyaltyPoints, Long corporateAccountId, String contactPhone,
                                 String contactEmail, Boolean wantInsurance) {}

    public record FareLine(String label, BigDecimal amount) {}

    public record FareBreakdown(List<FareLine> seatFares, BigDecimal baseAmount, String offerCode, BigDecimal offerDiscount,
                                int cashbackPoints, BigDecimal corporateDiscount, BigDecimal birthdayDiscount, int loyaltyPointsUsed,
                                BigDecimal loyaltyDiscount, BigDecimal insurance, BigDecimal convenienceFee, BigDecimal feeGstPercent,
                                BigDecimal feeGstAmount, String feeLabel, String gstLabel, String feeNote, BigDecimal totalAmount,
                                List<String> notes, String feeGstSplit, BigDecimal ticketGstPercent, BigDecimal ticketGstAmount,
                                String ticketGstSplit, List<ConvenienceFees.TaxLine> taxLines) {}

    public record PassengerView(Long id, String seatNumber, String name, int age, String gender, String assistance,
                                boolean lowerBerthPref, BigDecimal fare, BigDecimal paidAmount, String status, String ticketNo,
                                String qrToken, boolean qrValid, Instant boardedAt, BigDecimal refundAmount, boolean listedForResale,
                                String qrContent, BigDecimal feeShare, BigDecimal feeGstShare, BigDecimal feeRefundAmount,
                                BigDecimal ticketGstShare) {}

    public record TripSummary(Long tripId, String fromCity, String toCity, Instant departureAt, Instant arrivalAt, String operatorName,
                              String operatorPhone, String busName, String busNumber, boolean ac, String tripStatus, int delayMinutes,
                              String boardingPoint, String droppingPoint) {}

    public record BookingView(Long id, String bookingRef, String status, String source, TripSummary trip,
                              List<PassengerView> passengers, BigDecimal baseAmount, String offerCode, BigDecimal offerDiscount,
                              int cashbackPoints, BigDecimal corporateDiscount, BigDecimal birthdayDiscount, int loyaltyPointsUsed,
                              BigDecimal loyaltyDiscount, BigDecimal totalAmount, BigDecimal refundedAmount, Instant createdAt,
                              Instant expiresAt, Instant confirmedAt, Instant cancelledAt, String paymentStatus,
                              String ticketToken, String ticketQrContent, BigDecimal convenienceFee, BigDecimal feeGstPercent,
                              BigDecimal feeGstAmount, String feeLabel, String gstLabel, BigDecimal ticketGstPercent,
                              BigDecimal ticketGstAmount, List<ConvenienceFees.TaxLine> taxLines) {}

    // ------------------------------------------------------------------ quote

    private record Computed(BusTrip trip, List<TripSeat> seatRows, Map<String, PassengerInput> bySeat, FareBreakdown fare,
                            OfferService.Applied offer, CorporateAccount corporate) {}

    /** Fare breakdown for the seats the customer holds, without creating a booking. */
    @Transactional(readOnly = true)
    public FareBreakdown quote(Long userId, BookingRequest r) {
        return compute(userId, r, false).fare();
    }

    private Computed compute(Long userId, BookingRequest r, boolean forUpdate) {
        if (r.tripId() == null || r.passengers() == null || r.passengers().isEmpty()) {
            throw ApiException.badRequest("VALIDATION_FAILED", "Trip and at least one passenger are required");
        }
        BusTrip trip = trips.findById(r.tripId()).orElseThrow(() -> ApiException.notFound("Trip"));
        if (!trip.isBookable()) throw ApiException.conflict("TRIP_NOT_BOOKABLE", "This trip can no longer be booked");
        BusOperator op = operators.findById(trip.getOperatorId()).orElseThrow();
        if (!BusOperator.APPROVED.equals(op.getStatus())) throw ApiException.conflict("OPERATOR_UNAVAILABLE", "This operator is not taking new bookings now");

        Map<String, PassengerInput> bySeat = new LinkedHashMap<>();
        for (PassengerInput p : r.passengers()) {
            if (p.seatNumber() == null) throw ApiException.badRequest("VALIDATION_FAILED", "Every passenger needs a seat");
            if (bySeat.put(p.seatNumber().trim().toUpperCase(), p) != null) throw ApiException.badRequest("DUPLICATE_SEAT", "A seat is used twice");
        }
        List<TripSeat> rows = forUpdate ? seats.lockSeats(trip.getId(), bySeat.keySet())
                : seats.findByTripIdOrderByDeckAscRowNoAscColNoAsc(trip.getId()).stream().filter(s -> bySeat.containsKey(s.getSeatNumber())).toList();
        if (rows.size() != bySeat.size()) throw ApiException.badRequest("SEAT_NOT_FOUND", "One or more seats do not exist");
        for (TripSeat s : rows) {
            if (!s.lockActiveFor(userId) || s.getBookingId() != null) {
                throw ApiException.conflict("SEAT_NOT_HELD", "Seat " + s.getSeatNumber() + " is not held for you. Please select seats again.");
            }
        }
        // Passenger checks (the ladies seat rule is checked here on the server).
        for (TripSeat s : rows) {
            PassengerInput p = resolveSaved(userId, bySeat.get(s.getSeatNumber()));
            bySeat.put(s.getSeatNumber(), p);
            if (p.name() == null || p.name().isBlank() || p.name().length() > 120) throw ApiException.badRequest("VALIDATION_FAILED", "Passenger name is required");
            if (p.age() == null || p.age() < 1 || p.age() > 120) throw ApiException.badRequest("VALIDATION_FAILED", "Passenger age must be 1-120");
            if (p.gender() == null || !GENDERS.contains(p.gender())) throw ApiException.badRequest("VALIDATION_FAILED", "Passenger gender is required");
            if (p.assistance() != null && !ASSISTANCE.contains(p.assistance())) throw ApiException.badRequest("VALIDATION_FAILED", "Unknown assistance type");
            if (s.isLadiesOnly() && !"FEMALE".equals(p.gender())) {
                throw ApiException.badRequest("LADIES_SEAT", "Seat " + s.getSeatNumber() + " is reserved for women");
            }
        }
        // Neighbour rule: nobody is seated right next to a stranger of the other gender (same booking may mix).
        if (settings.getBool(SeatGenderRule.SETTING, true)) {
            List<TripSeat> all = seats.findByTripIdOrderByDeckAscRowNoAscColNoAsc(trip.getId());
            Map<Long, String> genderBySeat = new HashMap<>();
            for (BookingPassenger bp : passengers.findByTripIdAndStatusOrderBySeatNumberAsc(trip.getId(), BookingPassenger.CONFIRMED)) {
                genderBySeat.put(bp.getTripSeatId(), bp.getGender());
            }
            for (TripSeat s : rows) {
                String problem = SeatGenderRule.problem(s.getSeatNumber(), SeatGenderRule.requiredGender(s, all, genderBySeat::get),
                        bySeat.get(s.getSeatNumber()).gender());
                if (problem != null) throw ApiException.badRequest("SEAT_GENDER_RULE", problem);
            }
        }

        List<String> notes = new ArrayList<>();
        List<FareLine> lines = rows.stream().map(s -> new FareLine("Seat " + s.getSeatNumber(), s.getLockedFare())).toList();
        BigDecimal base = lines.stream().map(FareLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal remaining = base;

        OfferService.Applied applied = null;
        if (r.offerCode() != null && !r.offerCode().isBlank()) {
            applied = offers.evaluate(r.offerCode(), userId, trip, base, rows.size());
            remaining = remaining.subtract(applied.discount());
        }
        CorporateAccount corp = null;
        BigDecimal corpDisc = BigDecimal.ZERO.setScale(2);
        if (r.corporateAccountId() != null) {
            corp = corpAccounts.findById(r.corporateAccountId()).filter(CorporateAccount::isActive)
                    .orElseThrow(() -> ApiException.notFound("Corporate account"));
            corpMembers.findByAccountIdAndUserIdAndActiveTrue(corp.getId(), userId)
                    .orElseThrow(() -> ApiException.forbidden("You are not a member of this corporate account"));
            corpDisc = remaining.multiply(corp.getDiscountPercent()).divide(BigDecimal.valueOf(100), 0, RoundingMode.DOWN).setScale(2);
            remaining = remaining.subtract(corpDisc);
        }
        BigDecimal bday = birthdayDiscount(userId, rows, remaining, notes);
        remaining = remaining.subtract(bday);
        int points = 0;
        if (Boolean.TRUE.equals(r.useLoyaltyPoints())) {
            points = Math.min(loyalty.redeemable(userId, remaining), Math.max(0, remaining.intValue() - 1));
            remaining = remaining.subtract(BigDecimal.valueOf(points));
            String resetNote = loyalty.resetNote(points == 0 ? 0 : loyalty.balance(userId) - points);
            if (resetNote != null) notes.add(resetNote);
        }
        if (Boolean.TRUE.equals(r.wantInsurance())) {
            notes.add("Travel insurance is not available yet: no authorised insurance partner is connected. No insurance is included.");
        }
        // Convenience fee + GST on it (Admin > Settings, BUS_FEES; off by default): on the seat fares, after all discounts.
        String boardingState = cities.findById(trip.getFromCityId()).map(City::getState).orElse(null);
        ConvenienceFees.Charge fee = fees.charge(base, rows.size(), boardingState);
        // GST on the ticket fare (off by default): kept apart from the fare, so it is never the operator's money.
        ConvenienceFees.TicketGst tg = fees.ticketGst(base, remaining, buses.findById(trip.getBusId()).map(Bus::isAc).orElse(false),
                op.isChargesOwnGst(), boardingState);
        FareBreakdown fb = new FareBreakdown(lines, base, applied == null ? null : applied.offer().getCode(),
                applied == null ? BigDecimal.ZERO.setScale(2) : applied.discount(), applied == null ? 0 : applied.cashbackPoints(),
                corpDisc, bday, points, BigDecimal.valueOf(points).setScale(2), BigDecimal.ZERO.setScale(2), fee.fee(), fee.gstPercent(),
                fee.gst(), fee.feeLabel(), fee.gstLabel(), fee.note(), remaining.add(fee.total()).add(tg.amount()).setScale(2), notes,
                fee.gstSplit(), tg.percent(), tg.amount(), tg.split(),
                fees.taxLines(tg.amount(), tg.percent(), tg.split(), fee.gst(), fee.gstPercent(), fee.gstSplit()));
        return new Computed(trip, rows, bySeat, fb, applied, corp);
    }

    private PassengerInput resolveSaved(Long userId, PassengerInput p) {
        if (p.savedPassengerId() == null) return p;
        SavedPassenger sp = saved.findById(p.savedPassengerId()).filter(x -> x.getUserId().equals(userId))
                .orElseThrow(() -> ApiException.notFound("Saved passenger"));
        return new PassengerInput(p.seatNumber(), sp.getName(), sp.getAge(), sp.getGender(),
                p.assistance() != null ? p.assistance() : sp.getAssistance(), p.lowerBerthPref(), sp.getId(), false);
    }

    /**
     * Birthday month discount (future feature, OFF by default): one ticket per year, in the customer's
     * birthday month, limited by the Admin budget and maximum.
     */
    private BigDecimal birthdayDiscount(Long userId, List<TripSeat> rows, BigDecimal remaining, List<String> notes) {
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        if (!settings.getBool("bus.birthday.enabled", false)) return zero;
        User u = users.findById(userId).orElse(null);
        if (u == null || u.getDateOfBirth() == null) return zero;
        LocalDate today = LocalDate.now(PricingService.IST);
        if (u.getDateOfBirth().getMonthValue() != today.getMonthValue()) return zero;
        Instant yearStart = today.withDayOfYear(1).atStartOfDay(PricingService.IST).toInstant();
        if (bookings.birthdayUsesSince(userId, yearStart) > 0) return zero;
        BigDecimal oneTicket = rows.stream().map(TripSeat::getLockedFare).max(Comparator.naturalOrder()).orElse(BigDecimal.ZERO);
        BigDecimal d = oneTicket.multiply(settings.getDecimal("bus.birthday.percent", BigDecimal.valueOf(50))).divide(BigDecimal.valueOf(100), 0, RoundingMode.DOWN);
        d = d.min(settings.getDecimal("bus.birthday.max_discount", BigDecimal.valueOf(300)));
        BigDecimal budget = settings.getDecimal("bus.birthday.budget_total", BigDecimal.ZERO);
        if (budget.signum() > 0) {
            BigDecimal left = budget.subtract(settings.getDecimal("bus.birthday.budget_used", BigDecimal.ZERO));
            d = d.min(left.max(BigDecimal.ZERO));
        }
        d = d.min(remaining.subtract(BigDecimal.ONE).max(BigDecimal.ZERO));
        if (d.signum() > 0) notes.add("Happy birthday! Birthday discount applied on one ticket.");
        return d.setScale(2);
    }

    // ------------------------------------------------------------------ create

    @Transactional
    public BookingView create(Long userId, BookingRequest r) {
        Computed c = compute(userId, r, true);
        BusTrip trip = c.trip();
        List<RouteStop> routeStops = stops.findByRouteIdOrderByMinutesFromStartAsc(trip.getRouteId());
        Long boarding = pickStop(routeStops, r.boardingStopId(), "BOARDING");
        Long dropping = pickStop(routeStops, r.droppingStopId(), "DROPPING");
        User user = users.findById(userId).orElseThrow();
        FareBreakdown f = c.fare();

        BusBooking b = new BusBooking();
        b.setBookingRef(Refs.next("BTB", 8));
        b.setUserId(userId);
        b.setTripId(trip.getId());
        b.setStatus(BusBooking.PENDING_PAYMENT);
        b.setSource(waitlistSource(trip.getId(), userId));
        b.setBoardingStopId(boarding);
        b.setDroppingStopId(dropping);
        b.setBaseAmount(f.baseAmount());
        b.setOfferDiscount(f.offerDiscount());
        b.setCashbackPoints(f.cashbackPoints());
        b.setCorporateDiscount(f.corporateDiscount());
        b.setBirthdayDiscount(f.birthdayDiscount());
        b.setLoyaltyPointsUsed(f.loyaltyPointsUsed());
        b.setLoyaltyDiscount(f.loyaltyDiscount());
        b.setConvenienceFee(f.convenienceFee());
        b.setFeeGstPercent(f.feeGstPercent());
        b.setFeeGstAmount(f.feeGstAmount());
        b.setFeeGstSplit(f.feeGstSplit());
        b.setTicketGstPercent(f.ticketGstPercent());
        b.setTicketGstAmount(f.ticketGstAmount());
        b.setTicketGstSplit(f.ticketGstSplit());
        b.setTotalAmount(f.totalAmount());
        b.setContactPhone(r.contactPhone() == null || r.contactPhone().isBlank() ? user.getPhone() : r.contactPhone().trim());
        b.setContactEmail(r.contactEmail() == null || r.contactEmail().isBlank() ? user.getEmail() : r.contactEmail().trim());
        if (c.corporate() != null) b.setCorporateAccountId(c.corporate().getId());
        Instant expires = c.seatRows().stream().map(TripSeat::getLockExpiresAt).min(Instant::compareTo).orElseThrow();
        b.setExpiresAt(expires);
        if (c.offer() != null) {
            b.setOfferId(c.offer().offer().getId());
            b.setOfferCode(c.offer().offer().getCode());
        }
        bookings.save(b);

        // Reserve limited things now; they are given back if the payment fails or the booking expires.
        if (c.offer() != null && !offers.consume(c.offer().offer().getId(), userId, b.getId(), f.offerDiscount())) {
            throw ApiException.badRequest("OFFER_LIMIT_REACHED", "This offer has just been fully used");
        }
        if (f.loyaltyPointsUsed() > 0) loyalty.redeem(userId, f.loyaltyPointsUsed(), "booking:" + b.getId());
        if (f.birthdayDiscount().signum() > 0) adjustBirthdayBudget(f.birthdayDiscount());

        // Split the amount actually paid across tickets in proportion to the seat price. The convenience fee and its
        // GST, and the GST on the fare, are split the same way but kept apart (fee_share / fee_gst_share / ticket_gst_share): paid_amount is the operator's fare.
        BigDecimal fareTotal = f.totalAmount().subtract(f.convenienceFee()).subtract(f.feeGstAmount()).subtract(f.ticketGstAmount());
        List<BookingPassenger> created = new ArrayList<>();
        BigDecimal allocated = BigDecimal.ZERO, feeAllocated = BigDecimal.ZERO, gstAllocated = BigDecimal.ZERO, ticketGstAllocated = BigDecimal.ZERO;
        for (int i = 0; i < c.seatRows().size(); i++) {
            TripSeat s = c.seatRows().get(i);
            PassengerInput p = c.bySeat().get(s.getSeatNumber());
            BookingPassenger bp = new BookingPassenger();
            bp.setBookingId(b.getId());
            bp.setTripId(trip.getId());
            bp.setTripSeatId(s.getId());
            bp.setSeatNumber(s.getSeatNumber());
            bp.setHolderUserId(userId);
            bp.setName(p.name().trim());
            bp.setAge(p.age());
            bp.setGender(p.gender());
            bp.setAssistance(p.assistance() == null ? (p.age() >= 60 ? "SENIOR" : "NONE") : p.assistance());
            bp.setLowerBerthPref(Boolean.TRUE.equals(p.lowerBerthPref()));
            bp.setFare(s.getLockedFare());
            boolean last = i == c.seatRows().size() - 1;
            BigDecimal share = last ? fareTotal.subtract(allocated) : split(s.getLockedFare(), fareTotal, f.baseAmount());
            BigDecimal feeShare = last ? f.convenienceFee().subtract(feeAllocated) : split(s.getLockedFare(), f.convenienceFee(), f.baseAmount());
            BigDecimal gstShare = last ? f.feeGstAmount().subtract(gstAllocated) : split(s.getLockedFare(), f.feeGstAmount(), f.baseAmount());
            BigDecimal ticketGstShare = last ? f.ticketGstAmount().subtract(ticketGstAllocated) : split(s.getLockedFare(), f.ticketGstAmount(), f.baseAmount());
            allocated = allocated.add(share);
            ticketGstAllocated = ticketGstAllocated.add(ticketGstShare);
            feeAllocated = feeAllocated.add(feeShare);
            gstAllocated = gstAllocated.add(gstShare);
            bp.setPaidAmount(share);
            bp.setFeeShare(feeShare);
            bp.setFeeGstShare(gstShare);
            bp.setTicketGstShare(ticketGstShare);
            created.add(passengers.save(bp));
            s.setBookingId(b.getId());
            if (Boolean.TRUE.equals(p.saveForLater()) && p.savedPassengerId() == null) savePassenger(userId, p.name(), p.age(), p.gender(), bp.getAssistance());
        }
        seats.saveAll(c.seatRows());
        return view(b, userId);
    }

    /** amount x (seatFare / allFares), to 2 decimals. All seats free (base 0): equal split is done by the last seat. */
    private static BigDecimal split(BigDecimal seatFare, BigDecimal amount, BigDecimal allFares) {
        if (allFares.signum() == 0) return BigDecimal.ZERO.setScale(2);
        return seatFare.multiply(amount).divide(allFares, 2, RoundingMode.HALF_UP);
    }

    private String waitlistSource(Long tripId, Long userId) {
        return waitlistOffered(tripId, userId) ? "WAITLIST" : "DIRECT";
    }

    private boolean waitlistOffered(Long tripId, Long userId) {
        return waitlist.mine(userId).stream().anyMatch(e -> e.getTripId().equals(tripId) && WaitlistEntry.OFFERED.equals(e.getStatus()));
    }

    private static Long pickStop(List<RouteStop> all, Long wanted, String type) {
        List<RouteStop> ofType = all.stream().filter(s -> type.equals(s.getStopType())).toList();
        if (wanted == null) {
            if (ofType.isEmpty()) return null;
            return ofType.get(0).getId();
        }
        return ofType.stream().filter(s -> s.getId().equals(wanted)).findFirst()
                .orElseThrow(() -> ApiException.badRequest("INVALID_STOP", "This " + type.toLowerCase() + " point is not on this route")).getId();
    }

    private void adjustBirthdayBudget(BigDecimal delta) {
        BigDecimal used = settings.getDecimal("bus.birthday.budget_used", BigDecimal.ZERO).add(delta).max(BigDecimal.ZERO);
        settings.update("bus.birthday.budget_used", used.toPlainString(), null, "Birthday discount budget used (system)");
    }

    // ------------------------------------------------------------------ pay

    @Transactional
    public Payment pay(Long userId, Long bookingId, String method, String idempotencyKey) {
        BusBooking b = bookings.findById(bookingId).filter(x -> x.getUserId().equals(userId)).orElseThrow(() -> ApiException.notFound("Booking"));
        if (!BusBooking.PENDING_PAYMENT.equals(b.getStatus())) {
            throw ApiException.conflict("BOOKING_NOT_PAYABLE", "This booking is " + b.getStatus().toLowerCase().replace('_', ' '));
        }
        if (b.getExpiresAt() != null && b.getExpiresAt().isBefore(Instant.now())) {
            throw ApiException.conflict("BOOKING_EXPIRED", "Seat hold time is over. Please select seats again.");
        }
        if ("CASH".equals(method)) throw ApiException.badRequest("PAYMENT_METHOD_DISABLED", "Bus tickets must be paid online");
        Payment p = payments.create(userId, PURPOSE, b.getId(), b.getTotalAmount(), method, idempotencyKey);
        b.setPaymentId(p.getId());
        bookings.save(b);
        return p;
    }

    @Override
    public String purpose() { return PURPOSE; }

    /** Payment succeeded: confirm seats and issue tickets. Returns false (→ full automatic refund) if the seats were lost. */
    @Override
    @Transactional
    public boolean onSuccess(Payment payment) {
        BusBooking b = bookings.lockById(payment.getReferenceId()).orElse(null);
        if (b == null) return false;
        if (BusBooking.CONFIRMED.equals(b.getStatus()) && payment.getId().equals(b.getPaymentId())) return true;
        if (!BusBooking.PENDING_PAYMENT.equals(b.getStatus())) {
            log.info("Booking {} is {} when payment {} arrived: refund", b.getBookingRef(), b.getStatus(), payment.getPaymentRef());
            return false;
        }
        List<BookingPassenger> pax = passengers.lockByBooking(b.getId());
        List<TripSeat> rows = seats.lockByIds(pax.stream().map(BookingPassenger::getTripSeatId).toList());
        BusTrip trip = trips.findById(b.getTripId()).orElseThrow();
        boolean seatsOk = rows.size() == pax.size() && rows.stream().allMatch(s -> TripSeat.LOCKED.equals(s.getStatus()) && b.getId().equals(s.getBookingId()));
        if (!seatsOk || BusTrip.CANCELLED.equals(trip.getStatus()) || !trip.getDepartureAt().isAfter(Instant.now())) {
            failBooking(b, pax, rows, BusBooking.EXPIRED);
            return false;
        }
        for (TripSeat s : rows) {
            s.setStatus(TripSeat.BOOKED);
            s.setLockExpiresAt(null);
        }
        seats.saveAll(rows);
        for (BookingPassenger p : pax) issueTicket(p);
        passengers.saveAll(pax);
        b.setStatus(BusBooking.CONFIRMED);
        b.setPaymentId(payment.getId());
        b.setConfirmedAt(Instant.now());
        bookings.save(b);

        // Points were used: what is left is cleared, and this booking's points start the new count.
        if (b.getLoyaltyPointsUsed() > 0) loyalty.resetAfterUse(b.getUserId(), "booking:" + b.getId());
        loyalty.earn(b.getUserId(), loyalty.pointsFor(b.getTotalAmount()), "EARN", "booking:" + b.getId());
        if (b.getCashbackPoints() > 0) loyalty.earn(b.getUserId(), b.getCashbackPoints(), "CASHBACK", "booking:" + b.getId());
        User u = users.findById(b.getUserId()).orElseThrow();
        if (u.getReferredBy() != null && bookings.countByUserIdAndStatusIn(u.getId(), List.of(BusBooking.CONFIRMED, BusBooking.PARTIALLY_CANCELLED, BusBooking.CANCELLED)) == 1) {
            loyalty.earn(u.getReferredBy(), settings.getInt("bus.loyalty.referral_points", 100), "REFERRAL", "referral:" + u.getId());
        }
        waitlist.markAccepted(b.getTripId(), b.getUserId(), b.getId());
        notifications.notify(b.getUserId(), "BOOKING_CONFIRMED", Map.of("bookingRef", b.getBookingRef(),
                        "seats", pax.stream().map(BookingPassenger::getSeatNumber).collect(Collectors.joining(",")), "departure", DT.format(trip.getDepartureAt())),
                "Booking confirmed", "Your bus ticket " + b.getBookingRef() + " is confirmed.");
        return true;
    }

    void issueTicket(BookingPassenger p) {
        p.setStatus(BookingPassenger.CONFIRMED);
        p.setTicketNo(Refs.next("TKT", 10));
        p.setQrToken(Refs.token(24));
        p.setQrValid(true);
    }

    @Override
    @Transactional
    public void onFailure(Payment payment) {
        BusBooking b = bookings.lockById(payment.getReferenceId()).orElse(null);
        if (b == null || !BusBooking.PENDING_PAYMENT.equals(b.getStatus())) return;
        List<BookingPassenger> pax = passengers.lockByBooking(b.getId());
        List<TripSeat> rows = seats.lockByIds(pax.stream().map(BookingPassenger::getTripSeatId).toList());
        failBooking(b, pax, rows, BusBooking.FAILED);
        notifications.notify(b.getUserId(), "PAYMENT_FAILED", Map.of("what", "bus booking " + b.getBookingRef()),
                "Payment failed", "Payment for booking " + b.getBookingRef() + " failed. The seats are released.");
    }

    /** Ends an unpaid booking: frees its seats and gives back the reserved offer, points and birthday budget. */
    private void failBooking(BusBooking b, List<BookingPassenger> pax, List<TripSeat> rows, String status) {
        boolean freed = false;
        for (TripSeat s : rows) {
            if (b.getId().equals(s.getBookingId()) && !TripSeat.BOOKED.equals(s.getStatus())) {
                s.release();
                freed = true;
            }
        }
        seats.saveAll(rows);
        pax.forEach(p -> p.setStatus(BookingPassenger.EXPIRED));
        passengers.saveAll(pax);
        b.setStatus(status);
        bookings.save(b);
        releaseReservations(b);
        if (freed) waitlist.onSeatsReleased(b.getTripId());
    }

    private void releaseReservations(BusBooking b) {
        offerUsages.findByBookingId(b.getId()).ifPresent(u -> {
            offerRepo.lockById(u.getOfferId()).ifPresent(o -> { o.setUsedCount(Math.max(0, o.getUsedCount() - 1)); offerRepo.save(o); });
            offerUsages.delete(u);
        });
        if (b.getLoyaltyPointsUsed() > 0) loyalty.earn(b.getUserId(), b.getLoyaltyPointsUsed(), "REVERSAL", "return:" + b.getId());
        if (b.getBirthdayDiscount().signum() > 0) adjustBirthdayBudget(b.getBirthdayDiscount().negate());
    }

    /** Scheduler: unpaid bookings past their hold time expire (a late payment is refunded automatically). */
    @Transactional
    public int expirePending() {
        int n = 0;
        for (Long id : bookings.expiredPending(Instant.now())) {
            BusBooking b = bookings.lockById(id).orElse(null);
            if (b == null || !BusBooking.PENDING_PAYMENT.equals(b.getStatus())) continue;
            List<BookingPassenger> pax = passengers.lockByBooking(b.getId());
            failBooking(b, pax, seats.lockByIds(pax.stream().map(BookingPassenger::getTripSeatId).toList()), BusBooking.EXPIRED);
            n++;
        }
        return n;
    }

    // ------------------------------------------------------------------ reading

    public List<BookingView> mine(Long userId, int page) {
        return bookings.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(page, 20)).stream().map(b -> view(b, userId)).toList();
    }

    public BookingView get(Long userId, Long bookingId) {
        BusBooking b = bookings.findById(bookingId).filter(x -> x.getUserId().equals(userId)).orElseThrow(() -> ApiException.notFound("Booking"));
        return view(b, userId);
    }

    public BusBooking requireOwn(Long userId, Long bookingId) {
        return bookings.findById(bookingId).filter(x -> x.getUserId().equals(userId)).orElseThrow(() -> ApiException.notFound("Booking"));
    }

    /** viewerUserId: QR tokens are shown only to the current ticket holder. null = staff/admin view (no QR tokens). */
    public BookingView view(BusBooking b, Long viewerUserId) {
        BusTrip t = trips.findById(b.getTripId()).orElseThrow();
        Bus bus = buses.findById(t.getBusId()).orElseThrow();
        BusOperator op = operators.findById(t.getOperatorId()).orElseThrow();
        String bp = b.getBoardingStopId() == null ? null : stops.findById(b.getBoardingStopId()).map(RouteStop::getName).orElse(null);
        String dp = b.getDroppingStopId() == null ? null : stops.findById(b.getDroppingStopId()).map(RouteStop::getName).orElse(null);
        TripSummary ts = new TripSummary(t.getId(), cityName(t.getFromCityId()), cityName(t.getToCityId()), t.getDepartureAt(), t.getArrivalAt(),
                op.getName(), op.getContactPhone(), bus.getName(), bus.getRegistrationNumber(), bus.isAc(), t.getStatus(), t.getDelayMinutes(), bp, dp);
        List<PassengerView> pv = passengers.findByBookingIdOrderByIdAsc(b.getId()).stream().map(p -> passengerView(p, viewerUserId)).toList();
        String payStatus = b.getPaymentId() == null ? null : paymentRepo.findById(b.getPaymentId()).map(Payment::getStatus).orElse(null);
        String bookingToken = bookingTokenFor(b, pv, viewerUserId);
        return new BookingView(b.getId(), b.getBookingRef(), b.getStatus(), b.getSource(), ts, pv, b.getBaseAmount(), b.getOfferCode(),
                b.getOfferDiscount(), b.getCashbackPoints(), b.getCorporateDiscount(), b.getBirthdayDiscount(), b.getLoyaltyPointsUsed(),
                b.getLoyaltyDiscount(), b.getTotalAmount(), b.getRefundedAmount(), b.getCreatedAt(), b.getExpiresAt(), b.getConfirmedAt(),
                b.getCancelledAt(), payStatus, bookingToken, TicketQr.bookingContent(bookingToken, customerWebUrl),
                nz(b.getConvenienceFee()), nz(b.getFeeGstPercent()), nz(b.getFeeGstAmount()), fees.feeLabel(), fees.gstLabel(),
                nz(b.getTicketGstPercent()), nz(b.getTicketGstAmount()), taxLines(b, b.getTicketGstAmount(), b.getFeeGstAmount()));
    }

    /** The booking ticket (all seats, one QR) is shown only to the booking's owner, and only while at least one of its seats is a valid ticket they hold. */
    private static String bookingTokenFor(BusBooking b, List<PassengerView> pv, Long viewerUserId) {
        if (viewerUserId == null || !viewerUserId.equals(b.getUserId()) || b.getTicketToken() == null) return null;
        return pv.stream().anyMatch(p -> p.qrToken() != null) ? b.getTicketToken() : null;
    }

    public PassengerView passengerView(BookingPassenger p, Long viewerUserId) {
        boolean holder = viewerUserId != null && viewerUserId.equals(p.getHolderUserId()) && BookingPassenger.CONFIRMED.equals(p.getStatus());
        boolean listed = BookingPassenger.CONFIRMED.equals(p.getStatus()) && resaleRepo.openForPassenger(p.getId()).isPresent();
        return new PassengerView(p.getId(), p.getSeatNumber(), p.getName(), p.getAge(), p.getGender(), p.getAssistance(), p.isLowerBerthPref(),
                p.getFare(), p.getPaidAmount(), p.getStatus(), p.getTicketNo(), holder ? p.getQrToken() : null, p.isQrValid(), p.getBoardedAt(),
                p.getRefundAmount().add(nz(p.getFeeRefundAmount())).add(nz(p.getTicketGstRefundAmount())), listed, holder ? TicketQr.content(p.getQrToken(), customerWebUrl) : null,
                nz(p.getFeeShare()), nz(p.getFeeGstShare()), nz(p.getFeeRefundAmount()), nz(p.getTicketGstShare()));
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO.setScale(2) : v; }

    /** GST lines for the whole booking or for one ticket's share, with the % and split saved when it was booked. */
    private List<ConvenienceFees.TaxLine> taxLines(BusBooking b, BigDecimal ticketGst, BigDecimal feeGst) {
        return fees.taxLines(nz(ticketGst), nz(b.getTicketGstPercent()), b.getTicketGstSplit(), nz(feeGst), nz(b.getFeeGstPercent()), b.getFeeGstSplit());
    }

    String cityName(Long id) { return cities.findById(id).map(City::getName).orElse("?"); }

    // ------------------------------------------------------------------ public ticket (QR link / PDF)

    /** What anyone holding the ticket link (or scanning its QR) sees. No phone numbers, no payment details. */
    public record PublicTicket(String bookingRef, String ticketNo, String status, boolean valid, Instant boardedAt,
                               String passengerName, int age, String gender, String seatNumber, BigDecimal fare,
                               String fromCity, String toCity, Instant departureAt, Instant arrivalAt, String operatorName,
                               String busName, String busNumber, boolean ac, String boardingPoint, String droppingPoint,
                               String tripStatus, int delayMinutes, String qrContent, BigDecimal convenienceFee, BigDecimal feeGst,
                               String feeLabel, String gstLabel, String gstin, BigDecimal ticketGst, List<ConvenienceFees.TaxLine> taxLines) {}

    public String qrContent(String token) { return TicketQr.content(token, customerWebUrl); }

    @Transactional(readOnly = true)
    public PublicTicket publicTicket(String scannedOrToken) {
        String token = TicketQr.tokenFrom(scannedOrToken);
        BookingPassenger p = token == null || token.isBlank() ? null : passengers.findByQrToken(token).orElse(null);
        if (p == null || BookingPassenger.PENDING.equals(p.getStatus())) throw ApiException.notFound("Ticket");
        BusBooking b = bookings.findById(p.getBookingId()).orElseThrow(() -> ApiException.notFound("Ticket"));
        BusTrip t = trips.findById(b.getTripId()).orElseThrow();
        Bus bus = buses.findById(t.getBusId()).orElseThrow();
        BusOperator op = operators.findById(t.getOperatorId()).orElseThrow();
        String bp = b.getBoardingStopId() == null ? null : stops.findById(b.getBoardingStopId()).map(RouteStop::getName).orElse(null);
        String dp = b.getDroppingStopId() == null ? null : stops.findById(b.getDroppingStopId()).map(RouteStop::getName).orElse(null);
        boolean valid = BookingPassenger.CONFIRMED.equals(p.getStatus()) && p.isQrValid();
        return new PublicTicket(b.getBookingRef(), p.getTicketNo(), p.getStatus(), valid, p.getBoardedAt(), p.getName(), p.getAge(),
                p.getGender(), p.getSeatNumber(), p.getPaidAmount() != null && p.getPaidAmount().signum() > 0 ? p.getPaidAmount() : p.getFare(),
                cityName(t.getFromCityId()), cityName(t.getToCityId()), t.getDepartureAt(), t.getArrivalAt(), op.getName(),
                bus.getName(), bus.getRegistrationNumber(), bus.isAc(), bp, dp, t.getStatus(), t.getDelayMinutes(),
                TicketQr.content(p.getQrToken(), customerWebUrl), nz(p.getFeeShare()), nz(p.getFeeGstShare()), fees.feeLabel(), fees.gstLabel(),
                gstinIf(nz(p.getFeeGstShare()).add(nz(p.getTicketGstShare()))), nz(p.getTicketGstShare()),
                taxLines(b, p.getTicketGstShare(), p.getFeeGstShare()));
    }

    /** Booking ticket: every seat of one booking on one page / PDF, with one QR. Same privacy as {@link PublicTicket}. */
    public record PublicBookingTicket(String bookingRef, String status, boolean valid, int validSeats, int boardedSeats,
                                      String fromCity, String toCity, Instant departureAt, Instant arrivalAt, String operatorName,
                                      String busName, String busNumber, boolean ac, String boardingPoint, String droppingPoint,
                                      String tripStatus, int delayMinutes, List<PublicTicket> tickets, String qrContent,
                                      BigDecimal convenienceFee, BigDecimal feeGst, String feeLabel, String gstLabel, String gstin,
                                      BigDecimal ticketGst, List<ConvenienceFees.TaxLine> taxLines) {}

    @Transactional(readOnly = true)
    public PublicBookingTicket publicBookingTicket(String scannedOrToken) {
        TicketQr.Scanned sc = TicketQr.parse(scannedOrToken);
        String token = sc.kind() == TicketQr.Kind.BOOKING ? sc.token() : (scannedOrToken == null ? null : scannedOrToken.trim());
        BusBooking b = token == null || token.isBlank() ? null : bookings.findByTicketToken(token).orElse(null);
        if (b == null) throw ApiException.notFound("Ticket");
        List<BookingPassenger> pax = passengers.findByBookingIdOrderByIdAsc(b.getId()).stream()
                .filter(p -> !BookingPassenger.PENDING.equals(p.getStatus()) && p.getTicketNo() != null).toList();
        if (pax.isEmpty()) throw ApiException.notFound("Ticket");
        BusTrip t = trips.findById(b.getTripId()).orElseThrow();
        Bus bus = buses.findById(t.getBusId()).orElseThrow();
        BusOperator op = operators.findById(t.getOperatorId()).orElseThrow();
        String bp = b.getBoardingStopId() == null ? null : stops.findById(b.getBoardingStopId()).map(RouteStop::getName).orElse(null);
        String dp = b.getDroppingStopId() == null ? null : stops.findById(b.getDroppingStopId()).map(RouteStop::getName).orElse(null);
        String from = cityName(t.getFromCityId()), to = cityName(t.getToCityId());
        List<PublicTicket> tickets = pax.stream().map(p -> {
            boolean valid = BookingPassenger.CONFIRMED.equals(p.getStatus()) && p.isQrValid();
            // The seat's own QR is not given out here: the booking QR covers all seats.
            return new PublicTicket(b.getBookingRef(), p.getTicketNo(), p.getStatus(), valid, p.getBoardedAt(), p.getName(), p.getAge(),
                    p.getGender(), p.getSeatNumber(), p.getPaidAmount() != null && p.getPaidAmount().signum() > 0 ? p.getPaidAmount() : p.getFare(),
                    from, to, t.getDepartureAt(), t.getArrivalAt(), op.getName(), bus.getName(), bus.getRegistrationNumber(), bus.isAc(), bp, dp,
                    t.getStatus(), t.getDelayMinutes(), null, nz(p.getFeeShare()), nz(p.getFeeGstShare()), fees.feeLabel(), fees.gstLabel(), null,
                    nz(p.getTicketGstShare()), taxLines(b, p.getTicketGstShare(), p.getFeeGstShare()));
        }).toList();
        BigDecimal feeGst = tickets.stream().map(PublicTicket::feeGst).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
        BigDecimal ticketGst = tickets.stream().map(PublicTicket::ticketGst).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
        int validSeats = (int) tickets.stream().filter(PublicTicket::valid).count();
        int boarded = (int) tickets.stream().filter(x -> x.boardedAt() != null).count();
        boolean valid = validSeats > 0 && !BusTrip.CANCELLED.equals(t.getStatus());
        return new PublicBookingTicket(b.getBookingRef(), b.getStatus(), valid, validSeats, boarded, from, to, t.getDepartureAt(), t.getArrivalAt(),
                op.getName(), bus.getName(), bus.getRegistrationNumber(), bus.isAc(), bp, dp, t.getStatus(), t.getDelayMinutes(), tickets,
                TicketQr.bookingContent(b.getTicketToken(), customerWebUrl),
                tickets.stream().map(PublicTicket::convenienceFee).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add),
                feeGst, fees.feeLabel(), fees.gstLabel(), gstinIf(feeGst.add(ticketGst)), ticketGst, taxLines(b, ticketGst, feeGst));
    }

    /** The GSTIN is printed only on tickets that carry GST. */
    private String gstinIf(BigDecimal gst) { return gst != null && gst.signum() > 0 ? fees.gstin() : null; }

    // ------------------------------------------------------------------ saved passengers

    @Transactional
    public SavedPassenger savePassenger(Long userId, String name, Integer age, String gender, String assistance) {
        if (name == null || name.isBlank() || age == null || age < 1 || age > 120 || gender == null || !GENDERS.contains(gender)) {
            throw ApiException.badRequest("VALIDATION_FAILED", "Name, age (1-120) and gender are required");
        }
        if (saved.findByUserIdOrderByNameAsc(userId).size() >= 20) throw ApiException.badRequest("TOO_MANY", "You can save up to 20 passengers");
        SavedPassenger sp = new SavedPassenger();
        sp.setUserId(userId);
        sp.setName(name.trim());
        sp.setAge(age);
        sp.setGender(gender);
        sp.setAssistance(assistance == null || !ASSISTANCE.contains(assistance) ? "NONE" : assistance);
        return saved.save(sp);
    }

    public List<SavedPassenger> savedPassengers(Long userId) { return saved.findByUserIdOrderByNameAsc(userId); }

    @Transactional
    public void deleteSavedPassenger(Long userId, Long id) {
        SavedPassenger sp = saved.findById(id).filter(x -> x.getUserId().equals(userId)).orElseThrow(() -> ApiException.notFound("Saved passenger"));
        saved.delete(sp);
    }
}
