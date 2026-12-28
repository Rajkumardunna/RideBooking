package com.ridebokking.bus.web;

import com.ridebokking.bus.domain.*;
import com.ridebokking.bus.repo.BusRepositories.PassengerRepository;
import com.ridebokking.bus.service.*;
import com.ridebokking.common.ApiException;
import com.ridebokking.payment.Payment;
import com.ridebokking.security.CurrentUser;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** BookTheBus customer APIs (login required). */
@RestController
@RequestMapping("/api/bus")
public class BusCustomerController {

    private final OperatorService operators;
    private final SearchService search;
    private final SeatLockService seatLocks;
    private final BookingService bookings;
    private final CancellationService cancellations;
    private final ResaleService resale;
    private final WaitlistService waitlist;
    private final LoyaltyService loyalty;
    private final TripOpsService tripOps;
    private final BusBusinessService business;
    private final PassengerRepository passengers;
    @org.springframework.beans.factory.annotation.Autowired
    private BirthdayOffer birthday;

    public BusCustomerController(OperatorService operators, SearchService search, SeatLockService seatLocks, BookingService bookings,
                                 CancellationService cancellations, ResaleService resale, WaitlistService waitlist, LoyaltyService loyalty,
                                 TripOpsService tripOps, BusBusinessService business, PassengerRepository passengers) {
        this.operators = operators;
        this.search = search;
        this.seatLocks = seatLocks;
        this.bookings = bookings;
        this.cancellations = cancellations;
        this.resale = resale;
        this.waitlist = waitlist;
        this.loyalty = loyalty;
        this.tripOps = tripOps;
        this.business = business;
        this.passengers = passengers;
    }

    // ---- operator sign-up (any logged-in user; Admin approves) ----
    @PostMapping("/operators/register")
    public BusOperator registerOperator(@RequestBody OperatorService.RegisterRequest r) {
        return operators.register(CurrentUser.id(), r);
    }

    /** Home page card: happy birthday, or "add your date of birth". */
    @GetMapping("/birthday-offer")
    public BirthdayOffer.Card birthdayOffer() { return birthday.card(CurrentUser.id()); }

    // ---- search with history ----
    @PostMapping("/search")
    public List<SearchService.TripCard> search(@RequestBody SearchService.SearchRequest r) {
        return search.search(r, CurrentUser.id());
    }

    @GetMapping("/searches/recent")
    public List<SearchService.RecentSearch> recent() { return search.recent(CurrentUser.id()); }

    // ---- seats ----
    @GetMapping("/trips/{tripId}/seats")
    public List<SearchService.SeatView> seats(@PathVariable Long tripId) {
        return search.seatMap(tripId, CurrentUser.id(), BusPublicController.bookedGender(passengers, tripId));
    }

    public record SeatsRequest(List<String> seats) {}

    @PostMapping("/trips/{tripId}/lock")
    public SeatLockService.LockResult lock(@PathVariable Long tripId, @RequestBody SeatsRequest r) {
        return seatLocks.lock(CurrentUser.id(), tripId, r.seats());
    }

    @PostMapping("/trips/{tripId}/unlock")
    public Map<String, Object> unlock(@PathVariable Long tripId, @RequestBody SeatsRequest r) {
        seatLocks.unlock(CurrentUser.id(), tripId, r.seats());
        return Map.of("released", true);
    }

    // ---- booking ----
    @PostMapping("/bookings/quote")
    public BookingService.FareBreakdown quote(@RequestBody BookingService.BookingRequest r) {
        return bookings.quote(CurrentUser.id(), r);
    }

    @PostMapping("/bookings")
    public BookingService.BookingView create(@RequestBody BookingService.BookingRequest r) {
        return bookings.create(CurrentUser.id(), r);
    }

    public record PayRequest(String method) {}

    @PostMapping("/bookings/{id}/pay")
    public Payment pay(@PathVariable Long id, @RequestBody PayRequest r,
                       @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return bookings.pay(CurrentUser.id(), id, r.method(), key);
    }

    /** Cancels an unpaid booking, so its seats can be chosen again. */
    @PostMapping("/bookings/{id}/release")
    public BookingService.BookingView release(@PathVariable Long id) { return bookings.release(CurrentUser.id(), id); }

    @GetMapping("/bookings")
    public List<BookingService.BookingView> mine(@RequestParam(defaultValue = "0") int page) {
        return bookings.mine(CurrentUser.id(), page);
    }

    @GetMapping("/bookings/{id}")
    public BookingService.BookingView get(@PathVariable Long id) { return bookings.get(CurrentUser.id(), id); }

    /** Tickets the user holds (own bookings and tickets bought on resale). */
    @GetMapping("/tickets")
    public List<BookingService.PassengerView> tickets() {
        Long me = CurrentUser.id();
        return passengers.activeTicketsOf(me).stream().map(p -> bookings.passengerView(p, me)).toList();
    }

    /** E-ticket QR image (PNG). Only the current ticket holder gets it, and only while the ticket is valid. */
    @GetMapping(value = "/tickets/{passengerId}/qr.png", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> qr(@PathVariable Long passengerId) {
        BookingPassenger p = passengers.findById(passengerId).filter(x -> x.getHolderUserId().equals(CurrentUser.id()))
                .orElseThrow(() -> ApiException.notFound("Ticket"));
        if (!p.isQrValid() || !BookingPassenger.CONFIRMED.equals(p.getStatus())) throw ApiException.conflict("TICKET_NOT_VALID", "This ticket is no longer valid");
        return ResponseEntity.ok().header("Cache-Control", "no-store").contentType(MediaType.IMAGE_PNG)
                .body(TicketQr.png(bookings.qrContent(p.getQrToken()), 360));
    }

    @GetMapping("/bookings/{id}/tracking")
    public TripOpsService.Tracking tracking(@PathVariable Long id) { return tripOps.tracking(CurrentUser.id(), id); }

    public record CancelRequest(List<Long> passengerIds, String reason) {}

    @PostMapping("/bookings/{id}/cancel/preview")
    public CancellationService.CancelResult cancelPreview(@PathVariable Long id, @RequestBody(required = false) CancelRequest r) {
        return cancellations.preview(CurrentUser.id(), id, r == null ? null : r.passengerIds());
    }

    @PostMapping("/bookings/{id}/cancel")
    public CancellationService.CancelResult cancel(@PathVariable Long id, @RequestBody(required = false) CancelRequest r) {
        return cancellations.customerCancel(CurrentUser.id(), id, r == null ? null : r.passengerIds(), r == null ? null : r.reason());
    }

    public record RatingRequest(int rating, String comment) {}

    @PostMapping("/bookings/{id}/rating")
    public BusRating rate(@PathVariable Long id, @RequestBody RatingRequest r) {
        return tripOps.rate(CurrentUser.id(), id, r.rating(), r.comment());
    }

    // ---- saved passengers ----
    public record SavedRequest(String name, Integer age, String gender, String assistance) {}

    @GetMapping("/saved-passengers")
    public List<SavedPassenger> saved() { return bookings.savedPassengers(CurrentUser.id()); }

    @PostMapping("/saved-passengers")
    public SavedPassenger addSaved(@RequestBody SavedRequest r) {
        return bookings.savePassenger(CurrentUser.id(), r.name(), r.age(), r.gender(), r.assistance());
    }

    @DeleteMapping("/saved-passengers/{id}")
    public Map<String, Object> deleteSaved(@PathVariable Long id) {
        bookings.deleteSavedPassenger(CurrentUser.id(), id);
        return Map.of("deleted", true);
    }

    // ---- waitlist ----
    public record WaitlistRequest(int seats) {}

    @PostMapping("/trips/{tripId}/waitlist")
    public WaitlistEntry joinWaitlist(@PathVariable Long tripId, @RequestBody WaitlistRequest r) {
        return waitlist.join(CurrentUser.id(), tripId, r.seats());
    }

    @GetMapping("/waitlist")
    public List<WaitlistEntry> myWaitlist() { return waitlist.mine(CurrentUser.id()); }

    @DeleteMapping("/waitlist/{id}")
    public WaitlistEntry leaveWaitlist(@PathVariable Long id) { return waitlist.cancel(CurrentUser.id(), id); }

    // ---- resale ----
    @GetMapping("/resale")
    public List<ResaleService.ListingView> browse(@RequestParam(required = false) Long tripId) {
        return resale.browse(tripId, CurrentUser.id());
    }

    @GetMapping("/resale/mine")
    public List<ResaleService.ListingView> myListings() { return resale.mine(CurrentUser.id()); }

    public record ListRequest(Long passengerId, BigDecimal askingPrice) {}

    @PostMapping("/resale")
    public ResaleService.ListingView list(@RequestBody ListRequest r) {
        return resale.create(CurrentUser.id(), r.passengerId(), r.askingPrice());
    }

    @DeleteMapping("/resale/{id}")
    public ResaleService.ListingView withdraw(@PathVariable Long id) { return resale.withdraw(CurrentUser.id(), id); }

    public record BuyRequest(String passengerName, Integer passengerAge, String method) {}

    @PostMapping("/resale/{id}/buy")
    public Payment buy(@PathVariable Long id, @RequestBody BuyRequest r,
                       @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return resale.buy(CurrentUser.id(), id, r.passengerName(), r.passengerAge(), r.method(), key);
    }

    // ---- loyalty, corporate, insurance ----
    @GetMapping("/loyalty")
    public LoyaltyService.Summary loyalty() { return loyalty.summary(CurrentUser.id()); }

    @GetMapping("/corporate")
    public List<CorporateAccount> myCorporate() { return business.myCorporates(CurrentUser.id()); }

    @GetMapping("/corporate/{accountId}/invoice")
    public BusBusinessService.Invoice invoice(@PathVariable Long accountId) {
        return business.invoice(accountId, CurrentUser.id(), false);
    }

    @GetMapping("/insurance")
    public Map<String, Object> insurance() { return business.insuranceStatus(); }
}
