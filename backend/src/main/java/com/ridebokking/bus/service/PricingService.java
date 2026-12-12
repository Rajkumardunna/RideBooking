package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.BusTrip;
import com.ridebokking.bus.domain.PricingRule;
import com.ridebokking.bus.repo.BusRepositories.PricingRuleRepository;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.common.settings.SettingsService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dynamic pricing. Seat price = base fare x (all matching rule multipliers), then kept inside the
 * Admin limits (bus.pricing.min_multiplier .. max_multiplier) and rounded to whole rupees.
 * The price is frozen on the seat when it is locked, so later rule changes never change a
 * booking that is in progress or confirmed.
 */
@Service
public class PricingService {

    public static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    public static final Set<String> TYPES = Set.of("WEEKEND", "FESTIVAL", "PEAK_SEASON", "EARLY_BIRD", "LAST_MINUTE", "ROUTE", "SEAT_CATEGORY");

    private final PricingRuleRepository rules;
    private final SettingsService settings;
    private final AuditService audit;

    public PricingService(PricingRuleRepository rules, SettingsService settings, AuditService audit) {
        this.rules = rules;
        this.settings = settings;
        this.audit = audit;
    }

    public BigDecimal seatPrice(BusTrip trip, String seatType, Instant now) {
        return seatPrice(trip, seatType, now, rules.applicable(trip.getOperatorId(), trip.getRouteId()));
    }

    public BigDecimal seatPrice(BusTrip trip, String seatType, Instant now, List<PricingRule> applicable) {
        BigDecimal m = BigDecimal.ONE;
        LocalDate travelDay = trip.getDepartureAt().atZone(IST).toLocalDate();
        long hoursBefore = Duration.between(now, trip.getDepartureAt()).toHours();
        long daysBefore = Duration.between(now, trip.getDepartureAt()).toDays();
        for (PricingRule r : applicable) {
            if (matches(r, trip, seatType, travelDay, hoursBefore, daysBefore)) m = m.multiply(r.getMultiplier());
        }
        BigDecimal min = settings.getDecimal("bus.pricing.min_multiplier", new BigDecimal("0.70"));
        BigDecimal max = settings.getDecimal("bus.pricing.max_multiplier", new BigDecimal("1.50"));
        if (m.compareTo(min) < 0) m = min;
        if (m.compareTo(max) > 0) m = max;
        return trip.getBaseFare().multiply(m).setScale(0, RoundingMode.HALF_UP).setScale(2, RoundingMode.UNNECESSARY);
    }

    static boolean matches(PricingRule r, BusTrip trip, String seatType, LocalDate day, long hoursBefore, long daysBefore) {
        if (r.getRouteId() != null && !r.getRouteId().equals(trip.getRouteId())) return false;
        if (r.getOperatorId() != null && !r.getOperatorId().equals(trip.getOperatorId())) return false;
        if (r.getSeatType() != null && !r.getSeatType().equals(seatType)) return false;
        boolean inDates = (r.getStartDate() == null || !day.isBefore(r.getStartDate())) && (r.getEndDate() == null || !day.isAfter(r.getEndDate()));
        return switch (r.getRuleType()) {
            case "WEEKEND" -> inDates && (day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY);
            case "FESTIVAL", "PEAK_SEASON" -> r.getStartDate() != null && inDates;
            case "EARLY_BIRD" -> inDates && r.getMinDaysBefore() != null && daysBefore >= r.getMinDaysBefore();
            case "LAST_MINUTE" -> inDates && r.getMaxHoursBefore() != null && hoursBefore >= 0 && hoursBefore <= r.getMaxHoursBefore();
            case "ROUTE", "SEAT_CATEGORY" -> inDates;
            default -> false;
        };
    }

    public record RuleRequest(String name, String ruleType, Long routeId, String seatType, BigDecimal multiplier,
                              LocalDate startDate, LocalDate endDate, Integer minDaysBefore, Integer maxHoursBefore, Boolean active) {}

    /** operatorId null = platform rule created by Admin. Multiplier must stay inside Admin limits. */
    @Transactional
    public PricingRule save(PricingRule r, RuleRequest req, Long operatorId, Long actorId) {
        if (req.ruleType() == null || !TYPES.contains(req.ruleType())) throw ApiException.badRequest("INVALID_RULE_TYPE", "Unknown pricing rule type");
        if (req.multiplier() == null) throw ApiException.badRequest("VALIDATION_FAILED", "Multiplier is required");
        BigDecimal min = settings.getDecimal("bus.pricing.min_multiplier", new BigDecimal("0.70"));
        BigDecimal max = settings.getDecimal("bus.pricing.max_multiplier", new BigDecimal("1.50"));
        if (req.multiplier().compareTo(min) < 0 || req.multiplier().compareTo(max) > 0) {
            throw ApiException.badRequest("MULTIPLIER_OUT_OF_LIMIT", "Multiplier must be between " + min + " and " + max + " (Admin limit)");
        }
        if (("FESTIVAL".equals(req.ruleType()) || "PEAK_SEASON".equals(req.ruleType())) && (req.startDate() == null || req.endDate() == null)) {
            throw ApiException.badRequest("DATES_REQUIRED", "Festival and peak-season rules need start and end dates");
        }
        if ("EARLY_BIRD".equals(req.ruleType()) && req.minDaysBefore() == null) throw ApiException.badRequest("VALIDATION_FAILED", "minDaysBefore is required");
        if ("LAST_MINUTE".equals(req.ruleType()) && req.maxHoursBefore() == null) throw ApiException.badRequest("VALIDATION_FAILED", "maxHoursBefore is required");
        boolean isNew = r.getId() == null;
        String old = isNew ? null : r.getRuleType() + " x" + r.getMultiplier() + " active=" + r.isActive();
        r.setName(req.name() == null || req.name().isBlank() ? req.ruleType() : req.name().trim());
        r.setRuleType(req.ruleType());
        r.setOperatorId(operatorId);
        r.setRouteId(req.routeId());
        r.setSeatType(req.seatType());
        r.setMultiplier(req.multiplier());
        r.setStartDate(req.startDate());
        r.setEndDate(req.endDate());
        r.setMinDaysBefore(req.minDaysBefore());
        r.setMaxHoursBefore(req.maxHoursBefore());
        if (req.active() != null) r.setActive(req.active());
        r.setCreatedBy(actorId);
        rules.save(r);
        audit.record(actorId, isNew ? "PRICING_RULE_CREATED" : "PRICING_RULE_UPDATED", "PRICING_RULE", r.getId(), old,
                r.getRuleType() + " x" + r.getMultiplier() + " active=" + r.isActive(), null);
        return r;
    }
}
