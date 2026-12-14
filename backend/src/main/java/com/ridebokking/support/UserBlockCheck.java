package com.ridebokking.support;

import com.ridebokking.ride.BlockCheck;
import com.ridebokking.support.SupportRepositories.UserBlockRepository;
import org.springframework.stereotype.Component;

/**
 * The "Report and Block" rule used by ride matching (gap C1): a passenger and a driver are never
 * matched when either of them has blocked the other. Reads the user_blocks table.
 */
@Component
public class UserBlockCheck implements BlockCheck {

    private final UserBlockRepository blocks;

    public UserBlockCheck(UserBlockRepository blocks) {
        this.blocks = blocks;
    }

    @Override
    public boolean isBlocked(Long userA, Long userB) {
        return userA != null && userB != null && blocks.blockedEitherWay(userA, userB);
    }
}
