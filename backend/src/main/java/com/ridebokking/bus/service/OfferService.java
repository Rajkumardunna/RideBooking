package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.BusOffer;
import com.ridebokking.bus.domain.BusTrip;
import com.ridebokking.bus.domain.OfferUsage;
import com.ridebokking.bus.repo.BusRepositories.BookingRepository;
import com.ridebokking.bus.repo.BusRepositories.OfferRepository;
import com.ridebokking.bus.repo.BusRepositories.OfferUsageRepository;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Offers and promo codes. Only Admin creates offers (operator offers carry an operator id). */
@Service
public class OfferService {

    public static final Set<String> TYPES = Set.of("FIRST_BOOKING", "FESTIVAL", "ROUTE", "OPERATOR", "FAMILY", "GROUP", "PROMO");

    private final OfferRepository offers;
    private final OfferUsageRepository usages;
    private final BookingRepository bookings;
    private final AuditService audit;

    public OfferService(OfferRepository offers, OfferUsageRepository usages, BookingRepository bookings, AuditService audit) {
        this.offers = offers;
        this.usages = usages;
        this.bookings = bookings;
        this.audit = audit;
    }

    public record Applied(BusOffer offer, BigDecimal discount, int cashbackPoints) {}

    /** Checks every rule. Returns the discount (or cashback points) or throws a clear reason. */
    public Applied evaluate(String code, Long userId, BusTrip trip, BigDecimal amount, int passengers) {
        BusOffer o = offers.findByCodeIgnoreCase(code.trim()).orElseThrow(() -> ApiException.badRequest("OFFER_INVALID", "This offer code is not valid"));
        Instant now = Instant.now();
        if (!o.isActive() || now.isBefore(o.getValidFrom()) || !now.isBefore(o.getValidTo())) {
            throw ApiException.badRequest("OFFER_EXPIRED", "This offer has expired or is not active");
        }
        if (amount.compareTo(o.getMinAmount()) < 0) throw ApiException.badRequest("OFFER_MIN_AMOUNT", "Minimum booking amount for this offer is Rs " + o.getMinAmount());
        if (passengers < o.getMinPassengers()) throw ApiException.badRequest("OFFER_MIN_PASSENGERS", "This offer needs at least " + o.getMinPassengers() + " passengers");
        if (o.getRouteId() != null && !o.getRouteId().equals(trip.getRouteId())) throw ApiException.badRequest("OFFER_NOT_FOR_ROUTE", "This offer is not valid on this route");
        if (o.getOperatorId() != null && !o.getOperatorId().equals(trip.getOperatorId())) throw ApiException.badRequest("OFFER_NOT_FOR_OPERATOR", "This offer is not valid for this operator");
        if (o.getUsageLimitTotal() != null && o.getUsedCount() >= o.getUsageLimitTotal()) throw ApiException.badRequest("OFFER_LIMIT_REACHED", "This offer has been fully used");
        if (usages.countByOfferIdAndUserId(o.getId(), userId) >= o.getUsageLimitPerUser()) throw ApiException.badRequest("OFFER_ALREADY_USED", "You have already used this offer");
        if ("FIRST_BOOKING".equals(o.getOfferType())
                && bookings.countByUserIdAndStatusIn(userId, List.of("CONFIRMED", "PARTIALLY_CANCELLED", "CANCELLED")) > 0) {
            throw ApiException.badRequest("OFFER_FIRST_BOOKING_ONLY", "This offer is only for your first booking");
        }
        BigDecimal d = "PERCENT".equals(o.getDiscountType())
                ? amount.multiply(o.getDiscountValue()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                : o.getDiscountValue();
        if (o.getMaxDiscount() != null && d.compareTo(o.getMaxDiscount()) > 0) d = o.getMaxDiscount();
        if (d.compareTo(amount) > 0) d = amount;
        d = d.setScale(0, RoundingMode.DOWN).setScale(2, RoundingMode.UNNECESSARY);
        if (o.isCashback()) return new Applied(o, BigDecimal.ZERO.setScale(2), d.intValue());
        return new Applied(o, d, 0);
    }

    /** At payment success: re-check limits under a row lock and count the use. Returns false if no longer allowed. */
    @Transactional
    public boolean consume(Long offerId, Long userId, Long bookingId, BigDecimal amount) {
        BusOffer o = offers.lockById(offerId).orElse(null);
        if (o == null) return false;
        if (o.getUsageLimitTotal() != null && o.getUsedCount() >= o.getUsageLimitTotal()) return false;
        if (usages.countByOfferIdAndUserId(offerId, userId) >= o.getUsageLimitPerUser()) return false;
        o.setUsedCount(o.getUsedCount() + 1);
        offers.save(o);
        OfferUsage u = new OfferUsage();
        u.setOfferId(offerId);
        u.setUserId(userId);
        u.setBookingId(bookingId);
        u.setAmount(amount);
        usages.save(u);
        return true;
    }

    public List<BusOffer> currentOffers() { return offers.currentlyValid(Instant.now()); }

    public List<BusOffer> all() { return offers.findAllByOrderByIdDesc(); }

    public record OfferRequest(String code, String title, String description, String offerType, String discountType,
                               BigDecimal discountValue, BigDecimal maxDiscount, BigDecimal minAmount, Integer minPassengers,
                               Long routeId, Long operatorId, Instant validFrom, Instant validTo, Integer usageLimitTotal,
                               Integer usageLimitPerUser, Boolean cashback, Boolean active, String reason) {}

    @Transactional
    public BusOffer save(Long id, OfferRequest r, Long actorId) {
        BusOffer o = id == null ? new BusOffer() : offers.findById(id).orElseThrow(() -> ApiException.notFound("Offer"));
        if (id == null) {
            if (r.code() == null || !r.code().trim().matches("[A-Za-z0-9]{3,30}")) throw ApiException.badRequest("INVALID_CODE", "Code must be 3-30 letters/digits");
            if (offers.findByCodeIgnoreCase(r.code().trim()).isPresent()) throw ApiException.conflict("OFFER_CODE_EXISTS", "This code already exists");
            o.setCode(r.code().trim().toUpperCase());
        }
        if (r.title() != null) o.setTitle(r.title());
        if (r.description() != null) o.setDescription(r.description());
        if (r.offerType() != null) {
            if (!TYPES.contains(r.offerType())) throw ApiException.badRequest("INVALID_OFFER_TYPE", "Unknown offer type");
            o.setOfferType(r.offerType());
        }
        if (r.discountType() != null) {
            if (!"PERCENT".equals(r.discountType()) && !"FLAT".equals(r.discountType())) throw ApiException.badRequest("INVALID_DISCOUNT_TYPE", "PERCENT or FLAT");
            o.setDiscountType(r.discountType());
        }
        if (r.discountValue() != null) o.setDiscountValue(r.discountValue());
        if (r.maxDiscount() != null) o.setMaxDiscount(r.maxDiscount().signum() == 0 ? null : r.maxDiscount());
        if (r.minAmount() != null) o.setMinAmount(r.minAmount());
        if (r.minPassengers() != null) o.setMinPassengers(Math.max(1, r.minPassengers()));
        o.setRouteId(r.routeId() != null ? r.routeId() : (id == null ? null : o.getRouteId()));
        o.setOperatorId(r.operatorId() != null ? r.operatorId() : (id == null ? null : o.getOperatorId()));
        if (r.validFrom() != null) o.setValidFrom(r.validFrom());
        if (r.validTo() != null) o.setValidTo(r.validTo());
        if (r.usageLimitTotal() != null) o.setUsageLimitTotal(r.usageLimitTotal() <= 0 ? null : r.usageLimitTotal());
        if (r.usageLimitPerUser() != null) o.setUsageLimitPerUser(Math.max(1, r.usageLimitPerUser()));
        if (r.cashback() != null) o.setCashback(r.cashback());
        if (r.active() != null) o.setActive(r.active());
        if (o.getTitle() == null || o.getOfferType() == null || o.getDiscountType() == null || o.getDiscountValue() == null
                || o.getValidFrom() == null || o.getValidTo() == null) {
            throw ApiException.badRequest("VALIDATION_FAILED", "Title, type, discount and validity dates are required");
        }
        if ("PERCENT".equals(o.getDiscountType()) && (o.getDiscountValue().signum() <= 0 || o.getDiscountValue().compareTo(BigDecimal.valueOf(100)) > 0)) {
            throw ApiException.badRequest("INVALID_DISCOUNT", "Percent must be 1-100");
        }
        if (!o.getValidTo().isAfter(o.getValidFrom())) throw ApiException.badRequest("INVALID_DATES", "End must be after start");
        offers.save(o);
        audit.record(actorId, id == null ? "OFFER_CREATED" : "OFFER_UPDATED", "BUS_OFFER", o.getId(), null,
                o.getCode() + " " + o.getDiscountType() + " " + o.getDiscountValue() + " active=" + o.isActive(), r.reason());
        return o;
    }
}
