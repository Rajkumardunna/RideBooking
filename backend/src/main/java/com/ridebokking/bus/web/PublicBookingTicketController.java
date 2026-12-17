package com.ridebokking.bus.web;

import com.ridebokking.bus.service.BookingService;
import com.ridebokking.bus.service.TicketPdf;
import com.ridebokking.bus.service.TicketQr;
import com.ridebokking.common.ApiException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Booking ticket: all seats of one booking on one page and one PDF, with ONE QR that boarding staff scan to board every seat.
 * Like the seat ticket link, anyone holding the random booking token can see it; no phone numbers or payment details.
 */
@RestController
@RequestMapping("/api/public/booking-tickets")
public class PublicBookingTicketController {
    private final BookingService bookings;

    public PublicBookingTicketController(BookingService bookings) { this.bookings = bookings; }

    @GetMapping("/{token}")
    public ResponseEntity<BookingService.PublicBookingTicket> ticket(@PathVariable String token) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(bookings.publicBookingTicket(token));
    }

    /** QR image for the booking ticket page; only while at least one seat is valid. */
    @GetMapping(value = "/{token}/qr.png", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> qr(@PathVariable String token) {
        BookingService.PublicBookingTicket t = bookings.publicBookingTicket(token);
        if (!t.valid()) throw ApiException.conflict("TICKET_NOT_VALID", "This booking has no valid tickets");
        return ResponseEntity.ok().header("Cache-Control", "no-store").contentType(MediaType.IMAGE_PNG).body(TicketQr.png(t.qrContent(), 360));
    }

    @GetMapping(value = "/{token}/tickets.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> pdf(@PathVariable String token) {
        BookingService.PublicBookingTicket t = bookings.publicBookingTicket(token);
        String name = "RideBooking-tickets-" + (t.bookingRef() == null ? "bus" : t.bookingRef().replaceAll("[^A-Za-z0-9-]", "")) + ".pdf";
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .header("Content-Disposition", "inline; filename=\"" + name + "\"")
                .contentType(MediaType.APPLICATION_PDF).body(TicketPdf.renderBooking(t));
    }
}
