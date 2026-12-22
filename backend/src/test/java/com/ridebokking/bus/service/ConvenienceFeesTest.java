package com.ridebokking.bus.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class ConvenienceFeesTest {

    private static BigDecimal fee(String type, String value, String min, String max, String fares, int seats) {
        return ConvenienceFees.calculate(type, new BigDecimal(value), new BigDecimal(min), new BigDecimal(max), new BigDecimal(fares), seats);
    }

    @Test
    void feeTypesMinAndMax() {
        assertThat(fee("PER_SEAT", "15", "0", "0", "1198", 2)).isEqualByComparingTo("30");
        assertThat(fee("PER_BOOKING", "20", "0", "0", "1198", 2)).isEqualByComparingTo("20");
        assertThat(fee("PERCENT", "2", "0", "0", "599", 1)).isEqualByComparingTo("11.98");
        assertThat(fee("PERCENT", "2", "15", "0", "599", 1)).isEqualByComparingTo("15");     // minimum
        assertThat(fee("PERCENT", "2", "0", "50", "5000", 4)).isEqualByComparingTo("50");    // cap
        assertThat(fee("PER_SEAT", "0", "10", "0", "599", 1)).isZero();                      // value 0 = no fee
    }

    @Test
    void ticketFareTextShowsFeeAndGst() {
        assertThat(TicketPdf.fareText(new BigDecimal("599"), BigDecimal.ZERO, "Convenience fee", List.of())).isEqualTo("Rs. 599");
        assertThat(TicketPdf.fareText(new BigDecimal("599"), new BigDecimal("15"), "Convenience fee", List.of(
                new ConvenienceFees.TaxLine("CGST 9% on convenience fee", new BigDecimal("9"), new BigDecimal("1.35")),
                new ConvenienceFees.TaxLine("SGST 9% on convenience fee", new BigDecimal("9"), new BigDecimal("1.35")))))
                .isEqualTo("Rs. 599 + Convenience fee Rs. 15 + CGST 9% on convenience fee Rs. 1.35 + SGST 9% on convenience fee Rs. 1.35 = Rs. 616.70");
    }

    @Test
    void centralAndStateHalvesAreAlwaysEqual() {
        assertThat(ConvenienceFees.gstOn(new BigDecimal("599"), new BigDecimal("5"), "CGST_SGST")).isEqualByComparingTo("29.96"); // 14.98 + 14.98
        assertThat(ConvenienceFees.gstOn(new BigDecimal("599"), new BigDecimal("5"), "IGST")).isEqualByComparingTo("29.95");
    }
}
