package com.ridebokking.bus.service;

import com.ridebokking.common.settings.SettingsService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Bus ticket convenience fee, GST on that fee and GST on the ticket fare. Every value comes from Admin > Settings (category BUS_FEES);
 * all are OFF by default. The fee is worked out on the seat fares before discounts, so offers and points never
 * change it. The fee and its GST are RideBooking's money: they are added to the amount the customer pays but kept
 * apart from the ticket's paid amount, which is what the operator is settled on.
 */
@Component
public class ConvenienceFees {

    public static final String PER_SEAT = "PER_SEAT";
    public static final String PER_BOOKING = "PER_BOOKING";
    public static final String PERCENT = "PERCENT";

    /** How a GST amount is shown. AUTO (settings only) becomes CGST_SGST or IGST from the boarding state. */
    public static final String SINGLE = "SINGLE", CGST_SGST = "CGST_SGST", IGST = "IGST", AUTO = "AUTO";

    /** One GST line for the customer, ready to print, e.g. "CGST 9% on convenience fee". */
    public record TaxLine(String label, BigDecimal percent, BigDecimal amount) {}

    /** GST on the ticket fare. percent and amount are zero when it does not apply. */
    public record TicketGst(BigDecimal percent, BigDecimal amount, String split) {}

    /** Who cancelled, for the refund rules. */
    public enum CancelKind { CUSTOMER, ADMIN, TRIP }

    /** fee + gst = what is added to the fare. Labels/note are for display; note is null when not set. */
    public record Charge(BigDecimal fee, BigDecimal gstPercent, BigDecimal gst, String gstSplit, String feeLabel, String gstLabel, String note) {
        public BigDecimal total() { return fee.add(gst); }
    }

    private final SettingsService settings;

    public ConvenienceFees(SettingsService settings) { this.settings = settings; }

    /** boardingState = state of the city where the bus starts (used by the AUTO split). */
    public Charge charge(BigDecimal seatFares, int seatCount, String boardingState) {
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        String feeLabel = text("bus.convenience_fee.label", "Convenience fee");
        String gstLabel = text("bus.fee_gst.label", "GST");
        if (!settings.getBool("bus.convenience_fee.enabled", false)) return new Charge(zero, zero, zero, SINGLE, feeLabel, gstLabel, null);
        BigDecimal fee = calculate(settings.getString("bus.convenience_fee.type", PER_SEAT),
                settings.getDecimal("bus.convenience_fee.value", BigDecimal.ZERO), settings.getDecimal("bus.convenience_fee.min", BigDecimal.ZERO),
                settings.getDecimal("bus.convenience_fee.max", BigDecimal.ZERO), seatFares, seatCount);
        BigDecimal pct = settings.getBool("bus.fee_gst.enabled", false) && fee.signum() > 0
                ? settings.getDecimal("bus.fee_gst.percent", BigDecimal.valueOf(18)).setScale(2, RoundingMode.HALF_UP) : zero;
        String split = split("bus.fee_gst.split", CGST_SGST, boardingState);
        BigDecimal gst = gstOn(fee, pct, split);
        String note = fee.signum() > 0 ? text("bus.convenience_fee.note", null) : null;
        return new Charge(fee, pct, gst, split, feeLabel, gstLabel, note);
    }

    /** GST on the seat fares: base = the fares, afterDiscount = what is left after offers and points. */
    public TicketGst ticketGst(BigDecimal base, BigDecimal afterDiscount, boolean ac, boolean operatorChargesOwnGst, String boardingState) {
        String to = settings.getString("bus.ticket_gst.applies_to", "ALL").trim().toUpperCase();
        boolean applies = settings.getBool("bus.ticket_gst.enabled", false) && !operatorChargesOwnGst
                && ("ALL".equals(to) || ("AC".equals(to) && ac) || ("NON_AC".equals(to) && !ac));
        BigDecimal pct = settings.getDecimal("bus.ticket_gst.percent", BigDecimal.valueOf(5)).setScale(2, RoundingMode.HALF_UP);
        if (!applies || pct.signum() == 0) return new TicketGst(BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2), SINGLE);
        String split = split("bus.ticket_gst.split", AUTO, boardingState);
        boolean full = "FULL_FARE".equalsIgnoreCase(settings.getString("bus.ticket_gst.base", "AFTER_DISCOUNT").trim());
        return new TicketGst(pct, gstOn(full ? base : afterDiscount, pct, split), split);
    }

    /** With CGST + SGST both halves are always the same amount. */
    static BigDecimal gstOn(BigDecimal amount, BigDecimal pct, String split) {
        if (CGST_SGST.equals(split)) {
            return amount.multiply(pct).divide(BigDecimal.valueOf(200), 2, RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(2));
        }
        return amount.multiply(pct).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }

    private String split(String key, String dflt, String boardingState) {
        String v = settings.getString(key, dflt).trim().toUpperCase();
        if (!AUTO.equals(v)) return v;
        String home = text("bus.gst.home_state", null);
        return home == null || boardingState == null || boardingState.isBlank() || home.equalsIgnoreCase(boardingState.trim()) ? CGST_SGST : IGST;
    }

    /** The GST lines of a booking or ticket: ticket fare first, then the convenience fee. Empty when there is no GST. */
    public List<TaxLine> taxLines(BigDecimal ticketGst, BigDecimal ticketPct, String ticketSplit, BigDecimal feeGst, BigDecimal feePct, String feeSplit) {
        List<TaxLine> out = new java.util.ArrayList<>(lines(ticketGst, ticketPct, ticketSplit, text("bus.ticket_gst.label", "ticket fare")));
        out.addAll(lines(feeGst, feePct, feeSplit, feeLabel().toLowerCase()));
        return out;
    }

    private List<TaxLine> lines(BigDecimal amount, BigDecimal pct, String split, String on) {
        if (amount == null || amount.signum() <= 0) return List.of();
        if (CGST_SGST.equals(split)) {
            BigDecimal half = pct.divide(BigDecimal.valueOf(2)), central = amount.divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
            return List.of(line(text("bus.gst.cgst_label", "CGST"), half, on, central), line(text("bus.gst.sgst_label", "SGST"), half, on, amount.subtract(central)));
        }
        return List.of(line(IGST.equals(split) ? text("bus.gst.igst_label", "IGST") : gstLabel(), pct, on, amount));
    }

    private static TaxLine line(String name, BigDecimal pct, String on, BigDecimal amount) {
        BigDecimal p = pct.stripTrailingZeros();
        if (p.scale() < 0) p = p.setScale(0);
        return new TaxLine(name + " " + p.toPlainString() + "% on " + on, p, amount.setScale(2, RoundingMode.HALF_UP));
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
