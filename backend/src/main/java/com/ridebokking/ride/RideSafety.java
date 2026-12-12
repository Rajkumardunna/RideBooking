package com.ridebokking.ride;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** Asks every BlockCheck bean (if any). */
@Component
public class RideSafety {
    private final ObjectProvider<BlockCheck> checks;

    public RideSafety(ObjectProvider<BlockCheck> checks) {
        this.checks = checks;
    }

    public boolean blocked(Long a, Long b) {
        if (a == null || b == null) return false;
        return checks.orderedStream().anyMatch(c -> c.isBlocked(a, b));
    }
}
