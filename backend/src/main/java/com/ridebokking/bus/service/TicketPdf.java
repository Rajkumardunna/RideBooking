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
        cell(grid, "Fare", money(t.fare()), label, value);
        cell(grid, "Trip", nz(t.tripStatus()) + (t.delayMinutes() > 0 ? " - " + t.delayMinutes() + " min late" : ""), label, value);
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
        Paragraph note = new Paragraph("Carry a photo ID. Reach the boarding point 15 minutes early. Scanning the QR opens this ticket's details.", small);
        note.setSpacingBefore(10);
        doc.add(note);
        doc.close();
        return out.toByteArray();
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

    private static String nz(String s) { return s == null || s.isBlank() ? "-" : s; }
    private static String when(Instant i) { return i == null ? "-" : WHEN.format(i); }
    private static String money(BigDecimal b) { return b == null ? "-" : "Rs. " + b.stripTrailingZeros().toPlainString(); }
    private static String gender(String g) {
        if (g == null) return "-";
        return switch (g) { case "MALE" -> "Male"; case "FEMALE" -> "Female"; default -> "Other"; };
    }
}
