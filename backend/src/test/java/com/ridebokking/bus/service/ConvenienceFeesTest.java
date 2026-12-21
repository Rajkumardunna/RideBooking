package com.ridebokking.bus.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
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
        assertThat(TicketPdf.fareText(new BigDecimal("599"), BigDecimal.ZERO, BigDecimal.ZERO, "Convenience fee", "GST")).isEqualTo("Rs. 599");
        assertThat(TicketPdf.fareText(new BigDecimal("599"), new BigDecimal("15"), new BigDecimal("2.70"), "Convenience fee", "GST"))
                .isEqualTo("Rs. 599 + Convenience fee Rs. 15 + GST Rs. 2.70 = Rs. 616.70");
    }
}
