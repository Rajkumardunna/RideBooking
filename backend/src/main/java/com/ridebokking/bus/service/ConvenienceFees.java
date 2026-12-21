package com.ridebokking.bus.service;

import com.ridebokking.common.settings.SettingsService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

/**
 * Bus ticket convenience fee and GST on that fee. Every value comes from Admin > Settings (category BUS_FEES);
 * both are OFF by default. The fee is worked out on the seat fares before discounts, so offers and points never
 * change it. The fee and its GST are RideBooking's money: they are added to the amount the customer pays but kept
 * apart from the ticket's paid amount, which is what the operator is settled on.
 */
@Component
public class ConvenienceFees {

    public static final String PER_SEAT = "PER_SEAT";
    public static final String PER_BOOKING = "PER_BOOKING";
    public static final String PERCENT = "PERCENT";

    /** Who cancelled, for the refund rules. */
    public enum CancelKind { CUSTOMER, ADMIN, TRIP }

    /** fee + gst = what is added to the fare. Labels/note are for display; note is null when not set. */
    public record Charge(BigDecimal fee, BigDecimal gstPercent, BigDecimal gst, String feeLabel, String gstLabel, String note) {
        public BigDecimal total() { return fee.add(gst); }
    }

    private final SettingsService settings;

    public ConvenienceFees(SettingsService settings) { this.settings = settings; }

    public Charge charge(BigDecimal seatFares, int seatCount) {
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        String feeLabel = text("bus.convenience_fee.label", "Convenience fee");
        String gstLabel = text("bus.fee_gst.label", "GST");
        if (!settings.getBool("bus.convenience_fee.enabled", false)) return new Charge(zero, zero, zero, feeLabel, gstLabel, null);
        BigDecimal fee = calculate(settings.getString("bus.convenience_fee.type", PER_SEAT),
                settings.getDecimal("bus.convenience_fee.value", BigDecimal.ZERO), settings.getDecimal("bus.convenience_fee.min", BigDecimal.ZERO),
                settings.getDecimal("bus.convenience_fee.max", BigDecimal.ZERO), seatFares, seatCount);
        BigDecimal pct = settings.getBool("bus.fee_gst.enabled", false) && fee.signum() > 0
                ? settings.getDecimal("bus.fee_gst.percent", BigDecimal.valueOf(18)).setScale(2, RoundingMode.HALF_UP) : zero;
        BigDecimal gst = fee.multiply(pct).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        String note = fee.signum() > 0 ? text("bus.convenience_fee.note", null) : null;
        return new Charge(fee, pct, gst, feeLabel, gstLabel, note);
    }

    static BigDecimal calculate(String type, BigDecimal value, BigDecimal min, BigDecimal max, BigDecimal seatFares, int seatCount) {
        if (value == null || value.signum() <= 0 || seatCount <= 0) return BigDecimal.ZERO.setScale(2);
        BigDecimal fee = switch (type == null ? PER_SEAT : type.trim().toUpperCase()) {
            case PER_BOOKING -> value;
            case PERCENT -> seatFares.multiply(value).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            default -> value.multiply(BigDecimal.valueOf(seatCount));
        };
        if (min != null && min.signum() > 0) fee = fee.max(min);
        if (max != null && max.signum() > 0) fee = fee.min(max);
        return fee.setScale(2, RoundingMode.HALF_UP);
    }

    /** Whether the fee (and its GST) is given back for this kind of cancellation. */
    public boolean refundable(CancelKind kind) {
        return switch (kind) {
            case CUSTOMER -> settings.getBool("bus.convenience_fee.refund_on_customer_cancel", false);
            case ADMIN -> settings.getBool("bus.convenience_fee.refund_on_admin_cancel", true);
            case TRIP -> settings.getBool("bus.convenience_fee.refund_on_trip_cancel", true);
        };
    }

    public String feeLabel() { return text("bus.convenience_fee.label", "Convenience fee"); }

    public String gstLabel() { return text("bus.fee_gst.label", "GST"); }

    /** GSTIN for the ticket PDF, or null when not set. */
    public String gstin() { return text("bus.fee_gst.gstin", null); }

    private String text(String key, String dflt) {
        String v = settings.getString(key, dflt);
        return v == null || v.isBlank() || "-".equals(v.trim()) ? dflt : v.trim();
    }
}
