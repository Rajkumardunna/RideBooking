package com.ridebokking.bus.web;

import com.ridebokking.bus.service.BookingService;
import com.ridebokking.bus.service.TicketPdf;
import com.ridebokking.bus.service.TicketQr;
import com.ridebokking.common.ApiException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Ticket link that the QR and the WhatsApp message carry. Anyone holding the link (the random ticket token)
 * can see that one ticket; it shows no phone numbers or payment details.
 */
@RestController
@RequestMapping("/api/public/tickets")
public class PublicTicketController {
    private final BookingService bookings;

    public PublicTicketController(BookingService bookings) { this.bookings = bookings; }

    @GetMapping("/{token}")
    public ResponseEntity<BookingService.PublicTicket> ticket(@PathVariable String token) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(bookings.publicTicket(token));
    }

    /** QR image for the ticket page; only while the ticket is valid. */
    @GetMapping(value = "/{token}/qr.png", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> qr(@PathVariable String token) {
        BookingService.PublicTicket t = bookings.publicTicket(token);
        if (!t.valid()) throw ApiException.conflict("TICKET_NOT_VALID", "This ticket is no longer valid");
        return ResponseEntity.ok().header("Cache-Control", "no-store").contentType(MediaType.IMAGE_PNG).body(TicketQr.png(t.qrContent(), 360));
    }

    @GetMapping(value = "/{token}/ticket.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> pdf(@PathVariable String token) {
        BookingService.PublicTicket t = bookings.publicTicket(token);
        String name = "RideBooking-ticket-" + (t.ticketNo() == null ? "bus" : t.ticketNo().replaceAll("[^A-Za-z0-9-]", "")) + ".pdf";
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .header("Content-Disposition", "inline; filename=\"" + name + "\"")
                .contentType(MediaType.APPLICATION_PDF).body(TicketPdf.render(t));
    }
}
