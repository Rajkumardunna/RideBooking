package com.ridebokking.ride;

import com.ridebokking.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** Ratings and trip sharing for LocalRide and FriendlyRide. */
@RestController
public class RideController {

    private final RatingService ratings;
    private final TripShareService shares;
    private final RideRepositories.TripShareRepository shareRepo;

    public RideController(RatingService ratings, TripShareService shares, RideRepositories.TripShareRepository shareRepo) {
        this.ratings = ratings;
        this.shares = shares;
        this.shareRepo = shareRepo;
    }

    public record RateRequest(@NotBlank String rideType, @NotNull Long rideId, Long toUserId, @Min(1) @Max(5) int rating,
                              @Size(max = 500) String comment) {}
    public record ShareRequest(@NotBlank String rideType, @NotNull Long rideId, @Size(max = 80) String contactName, String contactPhone) {}

    @PostMapping("/api/rides/ratings")
    public Rating rate(@Valid @RequestBody RateRequest r) {
        return ratings.rate(CurrentUser.id(), r.rideType(), r.rideId(), r.toUserId(), r.rating(), r.comment());
    }

    @GetMapping("/api/rides/ratings/me")
    public Map<String, Object> myRating() { return ratings.summary(CurrentUser.id()); }

    @PostMapping("/api/rides/share")
    public TripShare share(@Valid @RequestBody ShareRequest r) {
        return shares.create(CurrentUser.id(), r.rideType(), r.rideId(), r.contactName(), r.contactPhone());
    }

    @GetMapping("/api/rides/share")
    public List<TripShare> myShares() { return shareRepo.findByUserIdOrderByCreatedAtDesc(CurrentUser.id()); }

    @DeleteMapping("/api/rides/share/{id}")
    public Map<String, Boolean> revoke(@PathVariable Long id) {
        shares.revoke(CurrentUser.id(), id);
        return Map.of("ok", true);
    }

    /** Public: no login. The token is the secret. */
    @GetMapping("/api/public/share/{token}")
    public Map<String, Object> publicView(@PathVariable String token) { return shares.publicView(token); }
}
