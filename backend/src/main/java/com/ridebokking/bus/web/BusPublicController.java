package com.ridebokking.bus.web;

import com.ridebokking.bus.domain.BookingPassenger;
import com.ridebokking.bus.domain.BusOffer;
import com.ridebokking.bus.repo.BusRepositories.PassengerRepository;
import com.ridebokking.bus.service.BusPlaceSearch;
import com.ridebokking.bus.service.InventoryService;
import com.ridebokking.bus.service.OfferService;
import com.ridebokking.bus.service.SearchService;
import com.ridebokking.security.CurrentUser;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

/** BookTheBus pages that work without login: search, trip details, seat map, offers. */
@RestController
@RequestMapping("/api/public/bus")
public class BusPublicController {

    private final SearchService search;
    private final OfferService offers;
    private final PassengerRepository passengers;
    private final InventoryService inventory;
    private final BusPlaceSearch places;

    public BusPublicController(SearchService search, OfferService offers, PassengerRepository passengers, InventoryService inventory,
                               BusPlaceSearch places) {
        this.places = places;
        this.search = search;
        this.offers = offers;
        this.passengers = passengers;
        this.inventory = inventory;
    }

    public record RefundTier(int hoursBeforeMin, int refundPercent) {}

    /** The platform's cancellation tiers (Admin > cancellation rules), for the website's refund promise and policy page.
     *  A bus may have its operator's own tiers; those are shown on the trip before payment. */
    @GetMapping("/cancellation-rules")
    public List<RefundTier> cancellationRules() {
        return inventory.tiers(null).stream().map(r -> new RefundTier(r.getHoursBeforeMin(), r.getRefundPercent())).toList();
    }

    /** From / To suggestions while typing: RideBooking cities first, then any town or village in India (at least 2 letters).
     *  state (optional) lists places in the customer's own state before the same name elsewhere. */
    @GetMapping("/places")
    public List<BusPlaceSearch.PlaceOption> places(@RequestParam(defaultValue = "") String q, @RequestParam(required = false) String state,
                                                   @RequestParam(defaultValue = "20") int limit) {
        return places.search(q, state, limit);
    }

    @PostMapping("/search")
    public List<SearchService.TripCard> search(@RequestBody SearchService.SearchRequest r) {
        return search.search(r, CurrentUser.idOrNull());
    }

    @GetMapping("/alternative-dates")
    public List<SearchService.DateOption> alternativeDates(@RequestParam Long fromCityId, @RequestParam Long toCityId,
                                                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return search.alternativeDates(fromCityId, toCityId, date);
    }

    /** Next day with seats on this route (empty body when none in the next 60 days). */
    @GetMapping("/next-available")
    public java.util.Map<String, Object> nextAvailable(@RequestParam Long fromCityId, @RequestParam Long toCityId,
                                                       @RequestParam(required = false) java.time.LocalDate date) {
        SearchService.DateOption d = search.nextAvailable(fromCityId, toCityId, date);
        return d == null ? java.util.Map.of() : java.util.Map.of("date", d.date(), "trips", d.trips(), "lowestPrice", d.lowestPrice() == null ? 0 : d.lowestPrice());
    }

    @GetMapping("/popular-routes")
    public List<SearchService.RouteOption> popular() { return search.popularRoutes(); }

    @GetMapping("/nearby-boarding-points")
    public List<SearchService.NearbyStop> nearby(@RequestParam double lat, @RequestParam double lng,
                                                 @RequestParam(defaultValue = "5") double radiusKm) {
        return search.nearbyBoardingPoints(lat, lng, radiusKm);
    }

    @GetMapping("/trips/{tripId}")
    public SearchService.TripDetail detail(@PathVariable Long tripId) { return search.detail(tripId); }

    @GetMapping("/compare")
    public List<SearchService.TripDetail> compare(@RequestParam List<Long> tripIds) { return search.compare(tripIds); }

    @GetMapping("/trips/{tripId}/seats")
    public List<SearchService.SeatView> seats(@PathVariable Long tripId) {
        return search.seatMap(tripId, CurrentUser.idOrNull(), bookedGender(passengers, tripId));
    }

    public record OfferCard(String code, String title, String description, String offerType, String discountType, BigDecimal discountValue,
                            BigDecimal maxDiscount, BigDecimal minAmount, int minPassengers, boolean cashback, Instant validTo) {}

    @GetMapping("/offers")
    public List<OfferCard> offers() {
        return offers.currentOffers().stream().map(BusPublicController::card).toList();
    }

    static OfferCard card(BusOffer o) {
        return new OfferCard(o.getCode(), o.getTitle(), o.getDescription(), o.getOfferType(), o.getDiscountType(), o.getDiscountValue(),
                o.getMaxDiscount(), o.getMinAmount(), o.getMinPassengers(), o.isCashback(), o.getValidTo());
    }

    /** Gender of the traveller on each booked seat, so women can see where women are seated (no names). */
    static Function<Long, String> bookedGender(PassengerRepository passengers, Long tripId) {
        Map<Long, String> m = new HashMap<>();
        for (BookingPassenger p : passengers.findByTripIdAndStatusOrderBySeatNumberAsc(tripId, BookingPassenger.CONFIRMED)) {
            m.put(p.getTripSeatId(), p.getGender());
        }
        return m::get;
    }
}
