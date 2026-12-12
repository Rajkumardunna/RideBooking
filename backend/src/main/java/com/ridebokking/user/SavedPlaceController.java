package com.ridebokking.user;

import com.ridebokking.common.ApiException;
import com.ridebokking.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** The signed-in user's saved places. Each user sees and changes only their own. */
@RestController
@RequestMapping("/api/me/places")
public class SavedPlaceController {
    static final int MAX_PLACES = 20;

    public interface SavedPlaceRepository extends JpaRepository<SavedPlace, Long> {
        List<SavedPlace> findByUserIdOrderByCreatedAtAsc(Long userId);
        long countByUserId(Long userId);
    }

    public record PlaceRequest(@NotBlank @Size(max = 40) String label, @NotBlank @Size(max = 300) String address,
                               @NotNull @DecimalMin("-90") @DecimalMax("90") Double latitude,
                               @NotNull @DecimalMin("-180") @DecimalMax("180") Double longitude) {}

    private final SavedPlaceRepository places;

    public SavedPlaceController(SavedPlaceRepository places) { this.places = places; }

    @GetMapping
    public List<SavedPlace> list() { return places.findByUserIdOrderByCreatedAtAsc(CurrentUser.id()); }

    @PostMapping
    @Transactional
    public SavedPlace add(@Valid @RequestBody PlaceRequest r) {
        Long me = CurrentUser.id();
        if (places.countByUserId(me) >= MAX_PLACES) throw ApiException.badRequest("TOO_MANY_PLACES", "You can save up to " + MAX_PLACES + " places");
        SavedPlace p = new SavedPlace();
        p.setUserId(me);
        apply(p, r);
        return places.save(p);
    }

    @PutMapping("/{id}")
    @Transactional
    public SavedPlace update(@PathVariable Long id, @Valid @RequestBody PlaceRequest r) {
        SavedPlace p = mine(id);
        apply(p, r);
        return places.save(p);
    }

    @DeleteMapping("/{id}")
    @Transactional
    public void delete(@PathVariable Long id) { places.delete(mine(id)); }

    private SavedPlace mine(Long id) {
        SavedPlace p = places.findById(id).orElseThrow(() -> ApiException.notFound("Saved place"));
        if (!p.getUserId().equals(CurrentUser.id())) throw ApiException.notFound("Saved place");
        return p;
    }

    private static void apply(SavedPlace p, PlaceRequest r) {
        p.setLabel(r.label().trim());
        p.setAddress(r.address().trim());
        p.setLatitude(r.latitude());
        p.setLongitude(r.longitude());
    }
}
