package com.ridebokking.localride;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalTime;

/**
 * Fare = (Base + Distance charge + Time charge) x time-of-day multiplier, but not less than the
 * minimum fare; then + waiting charge + booking fee - discount + unpaid cancellation fees from
 * earlier rides. The total is rounded to whole rupees.
 * Peak and night multipliers are not added together: the higher one is used.
 */
public final class FareCalculator {
    private FareCalculator() {}

    public record FareBreakdown(String vehicleType, double distanceKm, int minutes, int waitingMinutes,
                                BigDecimal baseFare, BigDecimal distanceCharge, BigDecimal timeCharge,
                                BigDecimal multiplier, String multiplierReason, boolean minimumApplied, BigDecimal tripFare,
                                BigDecimal waitingCharge, BigDecimal bookingFee, BigDecimal discount, BigDecimal previousDues,
                                BigDecimal firstRideDiscount, BigDecimal total) {

        /** First ride free: takes off the fare (at most cap; 0 = all of it). Dues from earlier rides are still paid. */
        FareBreakdown firstRideFree(BigDecimal cap) {
            BigDecimal fare = total.subtract(previousDues).max(BigDecimal.ZERO);
            BigDecimal off = cap.signum() > 0 ? fare.min(cap).setScale(2, RoundingMode.HALF_UP) : fare;
            return new FareBreakdown(vehicleType, distanceKm, minutes, waitingMinutes, baseFare, distanceCharge, timeCharge, multiplier,
                    multiplierReason, minimumApplied, tripFare, waitingCharge, bookingFee, discount, previousDues, off, total.subtract(off));
        }

        /** Small JSON string saved with the ride (no extra library needed). */
        public String toJson() {
            return "{\"vehicleType\":\"" + vehicleType + "\",\"distanceKm\":" + round2(distanceKm) + ",\"minutes\":" + minutes
                    + ",\"waitingMinutes\":" + waitingMinutes + ",\"baseFare\":" + baseFare + ",\"distanceCharge\":" + distanceCharge
                    + ",\"timeCharge\":" + timeCharge + ",\"multiplier\":" + multiplier + ",\"multiplierReason\":\"" + multiplierReason
                    + "\",\"minimumApplied\":" + minimumApplied + ",\"tripFare\":" + tripFare + ",\"waitingCharge\":" + waitingCharge
                    + ",\"bookingFee\":" + bookingFee + ",\"discount\":" + discount + ",\"previousDues\":" + previousDues
                    + ",\"firstRideDiscount\":" + firstRideDiscount
                    + ",\"total\":" + total + "}";
        }
    }

    public static FareBreakdown calculate(FareConfig c, double distanceKm, int minutes, int waitingMinutes,
                                          LocalTime timeOfDay, BigDecimal previousDues) {
        BigDecimal km = BigDecimal.valueOf(Math.max(0, distanceKm));
        BigDecimal base = c.getBaseFare();
        BigDecimal distanceCharge = money(c.getPerKm().multiply(km));
        BigDecimal timeCharge = money(c.getPerMinute().multiply(BigDecimal.valueOf(Math.max(0, minutes))));
        BigDecimal raw = base.add(distanceCharge).add(timeCharge);

        BigDecimal multiplier = BigDecimal.ONE;
        String reason = "NORMAL";
        if (isPeak(c.getPeakHours(), timeOfDay) && c.getPeakMultiplier().compareTo(multiplier) > 0) {
            multiplier = c.getPeakMultiplier();
            reason = "PEAK";
        }
        if (isNight(c.getNightStart(), c.getNightEnd(), timeOfDay) && c.getNightMultiplier().compareTo(multiplier) > 0) {
            multiplier = c.getNightMultiplier();
            reason = "NIGHT";
        }
        BigDecimal trip = money(raw.multiply(multiplier));
        boolean minimumApplied = false;
        if (trip.compareTo(c.getMinimumFare()) < 0) {
            trip = c.getMinimumFare().setScale(2, RoundingMode.HALF_UP);
            minimumApplied = true;
        }
        int chargeableWait = Math.max(0, waitingMinutes - c.getFreeWaitingMinutes());
        BigDecimal waiting = money(c.getWaitingPerMinute().multiply(BigDecimal.valueOf(chargeableWait)));
        BigDecimal discount = money(trip.multiply(c.getDiscountPercent()).divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP));
        BigDecimal dues = previousDues == null ? BigDecimal.ZERO.setScale(2) : previousDues.setScale(2, RoundingMode.HALF_UP);
        BigDecimal total = trip.add(waiting).add(c.getBookingFee()).subtract(discount).add(dues)
                .setScale(0, RoundingMode.HALF_UP).setScale(2, RoundingMode.UNNECESSARY);
        return new FareBreakdown(c.getVehicleType(), distanceKm, minutes, waitingMinutes, base.setScale(2, RoundingMode.HALF_UP),
                distanceCharge, timeCharge, multiplier, reason, minimumApplied, trip, waiting,
                c.getBookingFee().setScale(2, RoundingMode.HALF_UP), discount, dues,
                BigDecimal.ZERO.setScale(2), total);
    }

    static boolean isNight(LocalTime start, LocalTime end, LocalTime t) {
        if (start == null || end == null || t == null || start.equals(end)) return false;
        return start.isBefore(end) ? !t.isBefore(start) && t.isBefore(end) : !t.isBefore(start) || t.isBefore(end);
    }

    /** peakHours like "08:00-11:00,17:00-21:00". Bad parts are ignored. */
    static boolean isPeak(String peakHours, LocalTime t) {
        if (peakHours == null || peakHours.isBlank() || t == null) return false;
        for (String part : peakHours.split(",")) {
            String[] se = part.trim().split("-");
            if (se.length != 2) continue;
            try {
                if (isNight(LocalTime.parse(se[0].trim()), LocalTime.parse(se[1].trim()), t)) return true;
            } catch (RuntimeException ignored) {
                // skip invalid window
            }
        }
        return false;
    }

    private static BigDecimal money(BigDecimal v) { return v.setScale(2, RoundingMode.HALF_UP); }

    private static double round2(double v) { return Math.round(v * 100.0) / 100.0; }
}
