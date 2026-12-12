package com.ridebokking.ride;

/**
 * Hook for "Report and Block". The support module can provide a bean; when no bean exists,
 * nobody is treated as blocked. Rides call this before a passenger and driver are matched.
 */
public interface BlockCheck {
    /** True when either user has blocked the other. */
    boolean isBlocked(Long userA, Long userB);
}
