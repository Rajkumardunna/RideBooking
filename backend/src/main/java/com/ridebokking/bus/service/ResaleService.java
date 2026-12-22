package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.*;
import com.ridebokking.bus.repo.BusRepositories.*;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.Refs;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.notification.NotificationService;
import com.ridebokking.payment.Payment;
import com.ridebokking.payment.PaymentHandler;
import com.ridebokking.payment.PaymentService;
import com.ridebokking.user.User;
import com.ridebokking.user.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer-to-customer ticket resale.
 * Rules: until departure (Admin setting), only if the operator allows passenger transfer, price not
 * above the original fare and inside Admin limits, Admin fee, payment through the platform,
 * male ticket → male buyer and female ticket → female buyer, one sale only (row lock), no
 * cancellation while listed. The seller's ticket stays valid until the transfer succeeds; then its QR
 * is invalidated and the buyer gets a new ticket and QR. The seller's payout is released after transfer.
 */
@Service
public class ResaleService implements PaymentHandler {

    public static final String PURPOSE = "RESALE_PURCHASE";

    private final ResaleRepository listings;
    private final PassengerRepository passengers;
    private final BookingRepository bookings;
    private final TripRepository trips;
    private final TripSeatRepository seats;
    private final OperatorRepository operators;
    private final UserRepository users;
    private final PaymentService payments;
    private final SettingsService settings;
    private final NotificationService notifications;
    private final AuditService audit;
    private final BookingService bookingService;

    public ResaleService(ResaleRepository listings, PassengerRepository passengers, BookingRepository bookings, TripRepository trips,
                         TripSeatRepository seats, OperatorRepository operators, UserRepository users, PaymentService payments,
                         SettingsService settings, NotificationService notifications, AuditService audit, BookingService bookingService) {
        this.listings = listings;
        this.passengers = passengers;
        this.bookings = bookings;
        this.trips = trips;
        this.seats = seats;
        this.operators = operators;
        this.users = users;
        this.payments = payments;
        this.settings = settings;
        this.notifications = notifications;
        this.audit = audit;
        this.bookingService = bookingService;
    }

    public record ListingView(Long id, Long tripId, String fromCity, String toCity, Instant departureAt, String operatorName,
                              String seatNumber, String seatType, BigDecimal originalFare, BigDecimal askingPrice, String genderRestriction,
                              String status, boolean mine, BigDecimal platformFee, BigDecimal sellerPayout, String payoutStatus) {}

    private void checkOpen(BusTrip trip) {
        if (!settings.getBool("bus.resale.enabled", true)) throw ApiException.badRequest("RESALE_DISABLED", "Ticket resale is not available now");
        int closeMin = settings.getInt("bus.resale.close_minutes_before", 0);
        if (!trip.isBookable() || !trip.getDepartureAt().minus(Duration.ofMinutes(closeMin)).isAfter(Instant.now())) {
            throw ApiException.conflict("RESALE_CLOSED", "Resale is closed for this bus");
        }
        BusOperator op = operators.findById(trip.getOperatorId()).orElseThrow();
        if (!op.isSupportsTransfer()) throw ApiException.conflict("TRANSFER_NOT_SUPPORTED", "This operator does not allow passenger transfer, so resale is not possible");
    }

    @Transactional
    public ListingView create(Long userId, Long passengerId, BigDecimal askingPrice) {
        BookingPassenger p = passengers.lockByIds(List.of(passengerId)).stream().findFirst()
                .filter(x -> x.getHolderUserId().equals(userId)).orElseThrow(() -> ApiException.notFound("Ticket"));
        if (!BookingPassenger.CONFIRMED.equals(p.getStatus()) || p.getBoardedAt() != null) {
            throw ApiException.conflict("NOT_RESELLABLE", "Only a confirmed, not-boarded ticket can be resold");
        }
        BusTrip trip = trips.findById(p.getTripId()).orElseThrow();
        checkOpen(trip);
        if (listings.openForPassenger(p.getId()).isPresent()) throw ApiException.conflict("ALREADY_LISTED", "This ticket is already listed");
        if (!"MALE".equals(p.getGender()) && !"FEMALE".equals(p.getGender())) {
            throw ApiException.badRequest("RESALE_GENDER_UNSUPPORTED", "Resale is available for tickets of male or female passengers only");
        }
        if (askingPrice == null) throw ApiException.badRequest("VALIDATION_FAILED", "Price is required");
        BigDecimal original = p.getFare();
        BigDecimal minPct = settings.getDecimal("bus.resale.min_price_percent", BigDecimal.valueOf(50));
        BigDecimal maxPct = settings.getDecimal("bus.resale.max_price_percent", BigDecimal.valueOf(100)).min(BigDecimal.valueOf(100));
        BigDecimal min = original.multiply(minPct).divide(BigDecimal.valueOf(100), 2, RoundingMode.UP);
        BigDecimal max = original.multiply(maxPct).divide(BigDecimal.valueOf(100), 2, RoundingMode.DOWN);
        // A ticket bought with the birthday discount cannot be sold for more than was paid for it.
        BigDecimal paid = p.getPaidAmount();
        if (max.compareTo(paid) > 0 && bookings.findById(p.getBookingId()).filter(b -> b.getBirthdayDiscount().signum() > 0).isPresent()) {
            max = paid;
            min = min.min(max);
        }
        BigDecimal price = askingPrice.setScale(2, RoundingMode.HALF_UP);
        if (price.compareTo(min) < 0 || price.compareTo(max) > 0) {
            throw ApiException.badRequest("RESALE_PRICE_OUT_OF_LIMIT", "Price must be between Rs " + min + " and Rs " + max);
        }
        BigDecimal fee = price.multiply(settings.getDecimal("bus.resale.fee_percent", BigDecimal.valueOf(5))).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        ResaleListing l = new ResaleListing();
        l.setPassengerId(p.getId());
        l.setBookingId(p.getBookingId());
        l.setTripId(p.getTripId());
        l.setSellerUserId(userId);
        l.setOriginalFare(original);
        l.setAskingPrice(price);
        l.setPlatformFee(fee);
        l.setSellerPayout(price.subtract(fee));
        l.setGenderRestriction(p.getGender());
        listings.save(l);
        audit.record(userId, "RESALE_LISTED", "RESALE_LISTING", l.getId(), null, "ticket=" + p.getTicketNo() + " price=" + price, null);
        return view(l, userId);
    }

    @Transactional
    public ListingView withdraw(Long userId, Long listingId) {
        ResaleListing l = listings.lockById(listingId).filter(x -> x.getSellerUserId().equals(userId)).orElseThrow(() -> ApiException.notFound("Listing"));
        if (!ResaleListing.ACTIVE.equals(l.getStatus())) throw ApiException.conflict("LISTING_BUSY", "A buyer is paying for this ticket now; try again later");
        l.setStatus(ResaleListing.CANCELLED);
        listings.save(l);
        return view(l, userId);
    }

    public List<ListingView> browse(Long tripId, Long viewerId) {
        return listings.activeListings(tripId, Instant.now()).stream().map(l -> view(l, viewerId)).toList();
    }

    public List<ListingView> mine(Long userId) {
        return listings.findBySellerUserIdOrderByCreatedAtDesc(userId).stream().map(l -> view(l, userId)).toList();
    }

    /** Buyer starts the purchase: the listing is held for them while they pay. */
    @Transactional
    public Payment buy(Long buyerId, Long listingId, String passengerName, Integer passengerAge, String method, String idempotencyKey) {
        ResaleListing l = listings.lockById(listingId).orElseThrow(() -> ApiException.notFound("Listing"));
        if (l.getSellerUserId().equals(buyerId)) throw ApiException.badRequest("OWN_LISTING", "You cannot buy your own ticket");
        boolean heldForMe = ResaleListing.LOCKED.equals(l.getStatus()) && buyerId.equals(l.getBuyerUserId());
        boolean heldExpired = ResaleListing.LOCKED.equals(l.getStatus()) && l.getLockedUntil() != null && l.getLockedUntil().isBefore(Instant.now());
        if (!ResaleListing.ACTIVE.equals(l.getStatus()) && !heldForMe && !heldExpired) {
            throw ApiException.conflict("LISTING_NOT_AVAILABLE", "This ticket is no longer available");
        }
        BusTrip trip = trips.findById(l.getTripId()).orElseThrow();
        checkOpen(trip);
        User buyer = users.findById(buyerId).orElseThrow();
        if (buyer.getGender() == null || !buyer.getGender().equals(l.getGenderRestriction())) {
            throw ApiException.forbidden("This ticket is for a " + l.getGenderRestriction().toLowerCase() + " passenger. Please set your gender in your profile if it is missing.");
        }
        if (passengerName == null || passengerName.isBlank() || passengerAge == null || passengerAge < 1 || passengerAge > 120) {
            throw ApiException.badRequest("VALIDATION_FAILED", "Traveller name and age are required");
        }
        if ("CASH".equals(method)) throw ApiException.badRequest("PAYMENT_METHOD_DISABLED", "Resale tickets must be paid online");
        l.setStatus(ResaleListing.LOCKED);
        l.setBuyerUserId(buyerId);
        l.setBuyerName(passengerName.trim());
        l.setBuyerAge(passengerAge);
        l.setLockedUntil(Instant.now().plus(Duration.ofMinutes(settings.getInt("bus.resale.buyer_hold_minutes", 10))));
        Payment p = payments.create(buyerId, PURPOSE, l.getId(), l.getAskingPrice(), method, idempotencyKey);
        l.setPaymentId(p.getId());
        listings.save(l);
        return p;
    }

    @Override
    public String purpose() { return PURPOSE; }

    /** Payment done: transfer the ticket. Returns false (→ automatic refund) if the ticket can no longer move. */
    @Override
    @Transactional
    public boolean onSuccess(Payment payment) {
        ResaleListing l = listings.lockById(payment.getReferenceId()).orElse(null);
        if (l == null) return false;
        if (ResaleListing.SOLD.equals(l.getStatus()) && payment.getId().equals(l.getPaymentId())) return true;
        if (!ResaleListing.LOCKED.equals(l.getStatus()) || !payment.getUserId().equals(l.getBuyerUserId()) || !payment.getId().equals(l.getPaymentId())) {
            return false;
        }
        BookingPassenger old = passengers.lockByIds(List.of(l.getPassengerId())).get(0);
        BusTrip trip = trips.findById(l.getTripId()).orElseThrow();
        if (!BookingPassenger.CONFIRMED.equals(old.getStatus()) || old.getBoardedAt() != null || !trip.isBookable()) {
            l.setStatus(ResaleListing.EXPIRED);
            listings.save(l);
            return false;
        }
        // 1) the seller's ticket stops working
        old.setStatus(BookingPassenger.TRANSFERRED);
        old.setQrValid(false);
        passengers.save(old);
        // 2) a new booking + ticket + QR for the buyer
        BusBooking src = bookings.findById(old.getBookingId()).orElseThrow();
        BusBooking nb = new BusBooking();
        nb.setBookingRef(Refs.next("BTB", 8));
        nb.setUserId(l.getBuyerUserId());
        nb.setTripId(l.getTripId());
        nb.setStatus(BusBooking.CONFIRMED);
        nb.setSource("RESALE");
        nb.setBoardingStopId(src.getBoardingStopId());
        nb.setDroppingStopId(src.getDroppingStopId());
        nb.setBaseAmount(l.getAskingPrice());
        nb.setTotalAmount(l.getAskingPrice());
        User buyer = users.findById(l.getBuyerUserId()).orElseThrow();
        nb.setContactPhone(buyer.getPhone());
        nb.setContactEmail(buyer.getEmail());
        nb.setPaymentId(payment.getId());
        nb.setConfirmedAt(Instant.now());
        bookings.save(nb);
        BookingPassenger np = new BookingPassenger();
        np.setBookingId(nb.getId());
        np.setTripId(old.getTripId());
        np.setTripSeatId(old.getTripSeatId());
        np.setSeatNumber(old.getSeatNumber());
        np.setHolderUserId(l.getBuyerUserId());
        np.setName(l.getBuyerName());
        np.setAge(l.getBuyerAge());
        np.setGender(buyer.getGender());
        np.setFare(old.getFare());
        np.setPaidAmount(l.getAskingPrice());
        bookingService.issueTicket(np);
        passengers.save(np);
        seats.findById(old.getTripSeatId()).ifPresent(s -> { s.setBookingId(nb.getId()); seats.save(s); });
        // 3) listing sold, seller payout released (bank transfer happens in the settlement run)
        l.setStatus(ResaleListing.SOLD);
        l.setSoldAt(Instant.now());
        l.setNewPassengerId(np.getId());
        l.setPayoutStatus("RELEASED");
        listings.save(l);
        audit.record(l.getBuyerUserId(), "RESALE_SOLD", "RESALE_LISTING", l.getId(), "ticket=" + old.getTicketNo(), "ticket=" + np.getTicketNo(),
                "payout=" + l.getSellerPayout());
        notifications.notify(l.getSellerUserId(), "RESALE_SOLD", Map.of("ticketNo", old.getTicketNo(), "amount", l.getSellerPayout()),
                "Ticket resold", "Your ticket " + old.getTicketNo() + " was sold. Rs " + l.getSellerPayout() + " will be paid to you.");
        notifications.notify(l.getBuyerUserId(), "RESALE_BOUGHT", Map.of("ticketNo", np.getTicketNo()),
                "Ticket purchased", "You bought ticket " + np.getTicketNo() + ".");
        return true;
    }

    @Override
    @Transactional
    public void onFailure(Payment payment) {
        listings.lockById(payment.getReferenceId()).ifPresent(l -> {
            if (ResaleListing.LOCKED.equals(l.getStatus()) && payment.getId().equals(l.getPaymentId())) {
                l.setStatus(ResaleListing.ACTIVE);
                l.setBuyerUserId(null);
                l.setBuyerName(null);
                l.setBuyerAge(null);
                l.setLockedUntil(null);
                l.setPaymentId(null);
                listings.save(l);
            }
        });
    }

    /** Scheduler: open listings end at departure. */
    @Transactional
    public int expireAtDeparture() {
        int n = 0;
        for (Long id : listings.openAfterDeparture(Instant.now())) {
            ResaleListing l = listings.lockById(id).orElse(null);
            if (l != null && ResaleListing.ACTIVE.equals(l.getStatus())) {
                l.setStatus(ResaleListing.EXPIRED);
                listings.save(l);
                n++;
            }
        }
        return n;
    }

    private ListingView view(ResaleListing l, Long viewerId) {
        BusTrip t = trips.findById(l.getTripId()).orElseThrow();
        BookingPassenger p = passengers.findById(l.getPassengerId()).orElseThrow();
        String seatType = seats.findById(p.getTripSeatId()).map(TripSeat::getSeatType).orElse(null);
        boolean mine = viewerId != null && viewerId.equals(l.getSellerUserId());
        return new ListingView(l.getId(), t.getId(), bookingService.cityName(t.getFromCityId()), bookingService.cityName(t.getToCityId()),
                t.getDepartureAt(), operators.findById(t.getOperatorId()).map(BusOperator::getName).orElse("?"), p.getSeatNumber(), seatType,
                l.getOriginalFare(), l.getAskingPrice(), l.getGenderRestriction(), l.getStatus(), mine,
                mine ? l.getPlatformFee() : null, mine ? l.getSellerPayout() : null, mine ? l.getPayoutStatus() : null);
    }
}
