package com.ridebokking.bus;

import static org.assertj.core.api.Assertions.assertThat;

import com.ridebokking.bus.service.TicketQr;
import org.junit.jupiter.api.Test;

class TicketQrTest {
    @Test
    void qrIsALinkWhenTheCustomerSiteIsKnown() {
        assertThat(TicketQr.content("abc", null)).isEqualTo("RBT:abc");
        assertThat(TicketQr.content("abc", " ")).isEqualTo("RBT:abc");
        assertThat(TicketQr.content("abc", "https://rb.example/")).isEqualTo("https://rb.example/t/abc");
    }

    @Test
    void scannerAcceptsOldAndNewQrs() {
        assertThat(TicketQr.tokenFrom("RBT:abc")).isEqualTo("abc");
        assertThat(TicketQr.tokenFrom("https://rb.example/t/abc")).isEqualTo("abc");
        assertThat(TicketQr.tokenFrom("https://rb.example/t/abc?x=1")).isEqualTo("abc");
        assertThat(TicketQr.tokenFrom("https://api.example/api/public/tickets/abc/ticket.pdf")).isEqualTo("abc");
        assertThat(TicketQr.tokenFrom(" abc ")).isEqualTo("abc");
        assertThat(TicketQr.tokenFrom("RBT:https://rb.example/t/abc")).isEqualTo("abc");
    }

    @Test
    void bookingQrIsReadAsABooking() {
        assertThat(TicketQr.bookingContent("abc", null)).isEqualTo("RBB:abc");
        assertThat(TicketQr.bookingContent("abc", "https://rb.example/")).isEqualTo("https://rb.example/b/abc");
        assertThat(TicketQr.parse("RBB:abc")).isEqualTo(new TicketQr.Scanned(TicketQr.Kind.BOOKING, "abc"));
        assertThat(TicketQr.parse("RBT:RBB:abc")).isEqualTo(new TicketQr.Scanned(TicketQr.Kind.BOOKING, "abc"));
        assertThat(TicketQr.parse("https://rb.example/b/abc?x=1")).isEqualTo(new TicketQr.Scanned(TicketQr.Kind.BOOKING, "abc"));
        assertThat(TicketQr.parse("https://api.example/api/public/booking-tickets/abc/tickets.pdf")).isEqualTo(new TicketQr.Scanned(TicketQr.Kind.BOOKING, "abc"));
        assertThat(TicketQr.parse("RBT:abc")).isEqualTo(new TicketQr.Scanned(TicketQr.Kind.SEAT, "abc"));
        assertThat(TicketQr.parse("https://rb.example/t/abc")).isEqualTo(new TicketQr.Scanned(TicketQr.Kind.SEAT, "abc"));
    }
}
