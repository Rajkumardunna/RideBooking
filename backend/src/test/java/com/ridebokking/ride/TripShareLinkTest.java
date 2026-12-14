package com.ridebokking.ride;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The SMS to a trusted contact must carry a link that opens: the customer website's /share/{token} page. */
class TripShareLinkTest {
    @Test
    void linkUsesTheCustomerWebsiteAddress() {
        TripShareService s = new TripShareService(null, null, null, null, "https://dev.example.test/");
        assertEquals("https://dev.example.test/share/abc", s.shareUrl("abc"));
    }

    @Test
    void noLinkWhenTheWebsiteAddressIsNotConfigured() {
        assertNull(new TripShareService(null, null, null, null, "").shareUrl("abc"));
        assertNull(new TripShareService(null, null, null, null, null).shareUrl("abc"));
    }
}
