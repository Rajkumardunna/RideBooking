package com.ridebokking.bus.service;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** One-page bus e-ticket PDF (sent on WhatsApp or downloaded). Uses the built-in Helvetica font, so the rupee sign is written "Rs.". */
public final class TicketPdf {
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE, d MMM yyyy, h:mm a", Locale.ENGLISH).withZone(IST);
    private static final Color BRAND = new Color(0x1E, 0x40, 0xAF);

    private TicketPdf() {}

    public static byte[] render(BookingService.PublicTicket t) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A5, 28, 28, 28, 28);
        PdfWriter.getInstance(doc, out);
        doc.addTitle("RideBooking ticket " + nz(t.ticketNo()));
        doc.addCreator("RideBooking");
        doc.open();

        Font brand = new Font(Font.HELVETICA, 16, Font.BOLD, BRAND);
        Font h = new Font(Font.HELVETICA, 13, Font.BOLD);
        Font label = new Font(Font.HELVETICA, 8, Font.NORMAL, Color.GRAY);
        Font value = new Font(Font.HELVETICA, 10, Font.BOLD);
        Font small = new Font(Font.HELVETICA, 8, Font.NORMAL, Color.DARK_GRAY);

        doc.add(new Paragraph("RideBooking - Bus e-ticket", brand));
        Paragraph route = new Paragraph(nz(t.fromCity()) + "  to  " + nz(t.toCity()), h);
        route.setSpacingBefore(6);
        doc.add(route);
        String state = t.valid() ? "CONFIRMED" : nz(t.status());
        Font stateFont = new Font(Font.HELVETICA, 10, Font.BOLD, t.valid() ? new Color(0x15, 0x80, 0x3D) : new Color(0xB9, 0x1C, 0x1C));
        doc.add(new Paragraph("Status: " + state + (t.boardedAt() != null ? "  (boarded " + when(t.boardedAt()) + ")" : ""), stateFont));

        PdfPTable grid = new PdfPTable(2);
        grid.setWidthPercentage(100);
        grid.setSpacingBefore(10);
        cell(grid, "Passenger", nz(t.passengerName()) + " (" + t.age() + ", " + gender(t.gender()) + ")", label, value);
        cell(grid, "Seat", nz(t.seatNumber()), label, value);
        cell(grid, "Ticket no.", nz(t.ticketNo()), label, value);
        cell(grid, "Booking ref.", nz(t.bookingRef()), label, value);
        cell(grid, "Departure", when(t.departureAt()), label, value);
        cell(grid, "Arrival", when(t.arrivalAt()), label, value);
        cell(grid, "Boarding point", nz(t.boardingPoint()), label, value);
        cell(grid, "Dropping point", nz(t.droppingPoint()), label, value);
        cell(grid, "Operator", nz(t.operatorName()), label, value);
        cell(grid, "Bus", nz(t.busName()) + (t.busNumber() == null ? "" : " - " + t.busNumber()) + (t.ac() ? " (AC)" : ""), label, value);
        cell(grid, "Fare", fareText(t.fare(), t.convenienceFee(), t.feeLabel(), t.taxLines()), label, value);
        cell(grid, "Trip", tripText(t.tripStatus()) + (t.delayMinutes() > 0 ? " - " + t.delayMinutes() + " min late" : ""), label, value);
        doc.add(grid);

        if (t.valid() && t.qrContent() != null) {
            Image qr;
            try {
                qr = Image.getInstance(TicketQr.png(t.qrContent(), 300));
            } catch (java.io.IOException e) {
                throw new IllegalStateException("QR image failed", e);
            }
            qr.scaleAbsolute(150, 150);
            qr.setAlignment(Element.ALIGN_CENTER);
            qr.setSpacingBefore(8);
            doc.add(qr);
            Paragraph p = new Paragraph("Show this QR to the bus staff when you board.", small);
            p.setAlignment(Element.ALIGN_CENTER);
            doc.add(p);
        }
        Paragraph note = new Paragraph("Carry a photo ID. Reach the boarding point 15 minutes early. Scanning the QR opens this ticket's details." + gstinText(t.gstin()), small);
        note.setSpacingBefore(10);
        doc.add(note);
        doc.close();
        return out.toByteArray();
    }

    /** All seats of one booking in one PDF with ONE QR; boarding staff scan it once to board every valid seat. */
    public static byte[] renderBooking(BookingService.PublicBookingTicket b) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 32, 32, 32, 32);
        PdfWriter.getInstance(doc, out);
        doc.addTitle("RideBooking tickets " + nz(b.bookingRef()));
        doc.addCreator("RideBooking");
        doc.open();

        Font brand = new Font(Font.HELVETICA, 16, Font.BOLD, BRAND);
        Font h = new Font(Font.HELVETICA, 13, Font.BOLD);
        Font label = new Font(Font.HELVETICA, 8, Font.NORMAL, Color.GRAY);
        Font value = new Font(Font.HELVETICA, 10, Font.BOLD);
        Font head = new Font(Font.HELVETICA, 9, Font.BOLD, Color.WHITE);
        Font body = new Font(Font.HELVETICA, 9, Font.NORMAL);
        Font small = new Font(Font.HELVETICA, 8, Font.NORMAL, Color.DARK_GRAY);
        int seats = b.tickets().size();

        doc.add(new Paragraph("RideBooking - Bus e-tickets (" + seats + (seats == 1 ? " seat)" : " seats)"), brand));
        Paragraph route = new Paragraph(nz(b.fromCity()) + "  to  " + nz(b.toCity()), h);
        route.setSpacingBefore(6);
        doc.add(route);
        Font stateFont = new Font(Font.HELVETICA, 10, Font.BOLD, b.valid() ? new Color(0x15, 0x80, 0x3D) : new Color(0xB9, 0x1C, 0x1C));
        String state = b.valid() ? "CONFIRMED - " + b.validSeats() + " of " + seats + " seats valid" : "NOT VALID FOR BOARDING";
        if (b.boardedSeats() > 0) state += " (" + b.boardedSeats() + " boarded)";
        doc.add(new Paragraph("Status: " + state, stateFont));

        PdfPTable grid = new PdfPTable(2);
        grid.setWidthPercentage(100);
        grid.setSpacingBefore(10);
        cell(grid, "Booking ref.", nz(b.bookingRef()), label, value);
        cell(grid, "Seats", b.tickets().stream().map(BookingService.PublicTicket::seatNumber).collect(java.util.stream.Collectors.joining(", ")), label, value);
        cell(grid, "Departure", when(b.departureAt()), label, value);
        cell(grid, "Arrival", when(b.arrivalAt()), label, value);
        cell(grid, "Boarding point", nz(b.boardingPoint()), label, value);
        cell(grid, "Dropping point", nz(b.droppingPoint()), label, value);
        cell(grid, "Operator", nz(b.operatorName()), label, value);
        cell(grid, "Bus", nz(b.busName()) + (b.busNumber() == null ? "" : " - " + b.busNumber()) + (b.ac() ? " (AC)" : ""), label, value);
        doc.add(grid);

        PdfPTable list = new PdfPTable(new float[] {1.1f, 3.2f, 2.4f, 1.8f, 1.3f});
        list.setWidthPercentage(100);
        list.setSpacingBefore(12);
        for (String c : new String[] {"Seat", "Passenger", "Ticket no.", "Status", "Fare"}) {
            PdfPCell hc = new PdfPCell(new Phrase(c, head));
            hc.setBackgroundColor(BRAND);
            hc.setPadding(5);
            list.addCell(hc);
        }
        for (BookingService.PublicTicket t : b.tickets()) {
            String st = t.boardedAt() != null ? "Boarded" : t.valid() ? "Confirmed" : label(t.status());
            for (String c : new String[] {nz(t.seatNumber()), nz(t.passengerName()) + " (" + t.age() + ", " + gender(t.gender()) + ")",
                    nz(t.ticketNo()), st, money(t.fare())}) {
                PdfPCell bc = new PdfPCell(new Phrase(c, body));
                bc.setPadding(5);
                bc.setBorderColor(new Color(0xE5, 0xE7, 0xEB));
                list.addCell(bc);
            }
        }
        doc.add(list);
        BigDecimal fee = zero(b.convenienceFee()), gst = taxTotal(b.taxLines());
        if (fee.add(gst).signum() > 0) {
            BigDecimal fares = b.tickets().stream().map(BookingService.PublicTicket::fare).filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
            Paragraph sum = new Paragraph("Seat fares " + money(fares) + (fee.signum() > 0 ? "   " + nz(b.feeLabel()) + " " + money(fee) : "")
                    + taxText(b.taxLines(), "   ") + "   Total " + money(fares.add(fee).add(gst)), body);
            sum.setAlignment(Element.ALIGN_RIGHT);
            sum.setSpacingBefore(6);
            doc.add(sum);
        }

        if (b.valid() && b.qrContent() != null) {
            Image qr;
            try {
                qr = Image.getInstance(TicketQr.png(b.qrContent(), 300));
            } catch (java.io.IOException e) {
                throw new IllegalStateException("QR image failed", e);
            }
            qr.scaleAbsolute(170, 170);
            qr.setAlignment(Element.ALIGN_CENTER);
            qr.setSpacingBefore(10);
            doc.add(qr);
            Paragraph p = new Paragraph("One QR for all seats of this booking. Show it to the bus staff when you board.", small);
            p.setAlignment(Element.ALIGN_CENTER);
            doc.add(p);
        }
        Paragraph note = new Paragraph("Carry a photo ID. Reach the boarding point 15 minutes early. Scanning the QR opens these tickets' details."
                + gstinText(b.gstin()), small);
        note.setSpacingBefore(10);
        doc.add(note);
        doc.close();
        return out.toByteArray();
    }

    private static String label(String status) {
        if (status == null || status.isBlank()) return "-";
        String s = status.replace('_', ' ').toLowerCase(Locale.ENGLISH);
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static void cell(PdfPTable grid, String l, String v, Font lf, Font vf) {
        Phrase ph = new Phrase();
        ph.add(new Phrase(l + "\n", lf));
        ph.add(new Phrase(v, vf));
        PdfPCell c = new PdfPCell(ph);
        c.setPadding(6);
        c.setBorderColor(new Color(0xE5, 0xE7, 0xEB));
        grid.addCell(c);
    }

    /** "Rs. 599" or, with a fee and GST, "Rs. 599 + Convenience fee Rs. 15 + CGST 9% on convenience fee Rs. 1.35 + ... = Rs. 616.70". */
    static String fareText(BigDecimal fare, BigDecimal fee, String feeLabel, List<ConvenienceFees.TaxLine> taxes) {
        BigDecimal f = zero(fee), g = taxTotal(taxes);
        if (fare == null || f.add(g).signum() == 0) return money(fare);
        return money(fare) + (f.signum() > 0 ? " + " + nz(feeLabel) + " " + money(f) : "") + taxText(taxes, " + ")
                + " = " + money(fare.add(f).add(g));
    }

    private static BigDecimal taxTotal(List<ConvenienceFees.TaxLine> taxes) {
        return taxes.stream().map(ConvenienceFees.TaxLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static String taxText(List<ConvenienceFees.TaxLine> taxes, String before) {
        return taxes.stream().map(t -> before + t.label() + " " + money(t.amount())).collect(java.util.stream.Collectors.joining());
    }

    private static String gstinText(String gstin) { return gstin == null || gstin.isBlank() ? "" : " GSTIN: " + gstin.toUpperCase() + "."; }
    private static BigDecimal zero(BigDecimal b) { return b == null ? BigDecimal.ZERO : b; }
    /** "Scheduled" instead of the code SCHEDULED. */
    private static String tripText(String status) {
        if (status == null || status.isBlank()) return "-";
        if ("ARRIVED".equals(status)) return "Completed";
        return status.charAt(0) + status.substring(1).toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
    }

    private static String nz(String s) { return s == null || s.isBlank() ? "-" : s; }
    private static String when(Instant i) { return i == null ? "-" : WHEN.format(i); }
    /** Whole rupees without paise ("Rs. 599"), otherwise always two decimals ("Rs. 2.70", never "Rs. 2.7"). */
    private static String money(BigDecimal b) {
        if (b == null) return "-";
        BigDecimal s = b.stripTrailingZeros();
        return "Rs. " + (s.scale() <= 0 ? s.setScale(0).toPlainString() : b.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString());
    }
    private static String gender(String g) {
        if (g == null) return "-";
        return switch (g) { case "MALE" -> "Male"; case "FEMALE" -> "Female"; default -> "Other"; };
    }
}
