package com.ridebokking.support;

import com.ridebokking.common.ApiException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The mobile app's SOS button sends LOCAL / FRIENDLY (the rating and trip-share names); both spellings must work. */
class SafetyRideTypeTest {
    @Test
    void shortAndLongRideTypeNamesAreAccepted() {
        assertEquals("LOCAL_RIDE", SafetyService.canonicalRideType("LOCAL"));
        assertEquals("FRIENDLY_RIDE", SafetyService.canonicalRideType("friendly"));
        assertEquals("LOCAL_RIDE", SafetyService.canonicalRideType("LOCAL_RIDE"));
        assertEquals("BUS", SafetyService.canonicalRideType("BUS"));
        assertNull(SafetyService.canonicalRideType(null));
        assertNull(SafetyService.canonicalRideType(" "));
    }

    @Test
    void unknownRideTypeIsRejected() {
        assertThrows(ApiException.class, () -> SafetyService.canonicalRideType("TRAIN"));
    }
}
