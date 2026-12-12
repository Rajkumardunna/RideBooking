package com.ridebokking.localride;

import static org.junit.jupiter.api.Assertions.*;

import com.ridebokking.localride.FareCalculator.FareBreakdown;
import java.math.BigDecimal;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class FareCalculatorTest {

    private static FareConfig cab() {
        FareConfig c = new FareConfig();
        c.setVehicleType("CAB");
        c.setBaseFare(new BigDecimal("50"));
        c.setPerKm(new BigDecimal("16"));
        c.setPerMinute(new BigDecimal("2"));
        c.setMinimumFare(new BigDecimal("100"));
        c.setBookingFee(new BigDecimal("20"));
        c.setPeakMultiplier(new BigDecimal("1.25"));
        c.setPeakHours("08:00-11:00,17:00-21:00");
        c.setNightMultiplier(new BigDecimal("1.5"));
        c.setNightStart(LocalTime.of(23, 0));
        c.setNightEnd(LocalTime.of(5, 0));
        c.setWaitingPerMinute(new BigDecimal("2"));
        c.setFreeWaitingMinutes(3);
        c.setDiscountPercent(BigDecimal.ZERO);
        return c;
    }

    private static final LocalTime NOON = LocalTime.of(13, 0);

    @Test
    void normalFare() {
        // 50 + 10km*16 + 20min*2 = 250; + booking 20 = 270
        FareBreakdown f = FareCalculator.calculate(cab(), 10, 20, 0, NOON, null);
        assertEquals(new BigDecimal("250.00"), f.tripFare());
        assertEquals(new BigDecimal("270.00"), f.total());
        assertEquals("NORMAL", f.multiplierReason());
        assertFalse(f.minimumApplied());
    }

    @Test
    void minimumFareApplies() {
        // 50 + 1*16 + 3*2 = 72 -> minimum 100; + booking 20 = 120
        FareBreakdown f = FareCalculator.calculate(cab(), 1, 3, 0, NOON, null);
        assertTrue(f.minimumApplied());
        assertEquals(new BigDecimal("100.00"), f.tripFare());
        assertEquals(new BigDecimal("120.00"), f.total());
    }

    @Test
    void peakMultiplier() {
        // 250 x 1.25 = 312.50 + 20 = 332.50 -> rounded to 333
        FareBreakdown f = FareCalculator.calculate(cab(), 10, 20, 0, LocalTime.of(9, 30), null);
        assertEquals("PEAK", f.multiplierReason());
        assertEquals(new BigDecimal("312.50"), f.tripFare());
        assertEquals(new BigDecimal("333.00"), f.total());
    }

    @Test
    void nightMultiplierAcrossMidnight() {
        assertEquals("NIGHT", FareCalculator.calculate(cab(), 10, 20, 0, LocalTime.of(23, 30), null).multiplierReason());
        FareBreakdown f = FareCalculator.calculate(cab(), 10, 20, 0, LocalTime.of(2, 0), null);
        assertEquals("NIGHT", f.multiplierReason());
        assertEquals(new BigDecimal("375.00"), f.tripFare()); // 250 x 1.5
        assertEquals("NORMAL", FareCalculator.calculate(cab(), 10, 20, 0, LocalTime.of(5, 0), null).multiplierReason());
    }

    @Test
    void higherMultiplierWinsWhenPeakAndNightOverlap() {
        FareConfig c = cab();
        c.setPeakHours("22:00-23:59");
        assertEquals("NIGHT", FareCalculator.calculate(c, 10, 20, 0, LocalTime.of(23, 30), null).multiplierReason());
    }

    @Test
    void waitingChargeAfterFreeMinutes() {
        // 8 min waiting, 3 free -> 5 x 2 = 10
        FareBreakdown f = FareCalculator.calculate(cab(), 10, 20, 8, NOON, null);
        assertEquals(new BigDecimal("10.00"), f.waitingCharge());
        assertEquals(new BigDecimal("280.00"), f.total());
        assertEquals(new BigDecimal("0.00"), FareCalculator.calculate(cab(), 10, 20, 2, NOON, null).waitingCharge());
    }

    @Test
    void discountAndPreviousDues() {
        FareConfig c = cab();
        c.setDiscountPercent(new BigDecimal("10"));
        FareBreakdown f = FareCalculator.calculate(c, 10, 20, 0, NOON, new BigDecimal("50"));
        assertEquals(new BigDecimal("25.00"), f.discount());
        assertEquals(new BigDecimal("295.00"), f.total()); // 250 - 25 + 20 + 50
        assertTrue(f.toJson().contains("\"total\":295.00"));
    }

    @Test
    void badPeakTextIsIgnored() {
        FareConfig c = cab();
        c.setPeakHours("rubbish,9-10");
        assertEquals("NORMAL", FareCalculator.calculate(c, 10, 20, 0, LocalTime.of(9, 30), null).multiplierReason());
    }
}
