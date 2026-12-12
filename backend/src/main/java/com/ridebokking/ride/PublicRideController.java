package com.ridebokking.ride;

import com.ridebokking.friendlyride.FriendlyRideService;
import com.ridebokking.localride.LocalRideController.EstimateRequest;
import com.ridebokking.localride.LocalRideService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import org.springframework.web.bind.annotation.*;

/**
 * Read-only ride information for guests (app "Explore as guest"): FriendlyRide search and LocalRide fare estimate.
 * No account is created and nothing is booked here; booking, payment and personal data stay behind login.
 * Results are the same as for a logged-in user, without anything personal to the caller (no unpaid fees, no blocks).
 */
@RestController
public class PublicRideController {

    private final FriendlyRideService friendly;
    private final LocalRideService local;

    public PublicRideController(FriendlyRideService friendly, LocalRideService local) {
        this.friendly = friendly;
        this.local = local;
    }

    @GetMapping("/api/public/friendlyride/search")
    public List<FriendlyRideService.TripView> friendlySearch(@RequestParam Long fromCityId, @RequestParam Long toCityId,
                                                             @RequestParam LocalDate date, @RequestParam(defaultValue = "1") int seats) {
        return friendly.search(null, fromCityId, toCityId, date, seats);
    }

    @PostMapping("/api/public/localride/estimate")
    public LocalRideService.EstimateResult localEstimate(@Valid @RequestBody EstimateRequest r) {
        return local.estimate(null, r.pickupLat(), r.pickupLng(), r.dropLat(), r.dropLng());
    }
}
