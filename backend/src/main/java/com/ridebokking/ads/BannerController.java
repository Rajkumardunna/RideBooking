package com.ridebokking.ads;

import com.ridebokking.security.CurrentUser;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Banner ads: Super Admin management (/api/admin/banners) and the public home list (/api/public/banners). */
@RestController
public class BannerController {

    private final BannerService service;

    public BannerController(BannerService service) { this.service = service; }

    @GetMapping("/api/admin/banners")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public List<HomeBanner> all() { return service.all(); }

    @PostMapping("/api/admin/banners")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public HomeBanner create(@RequestBody BannerService.BannerRequest r) { return service.save(null, r, CurrentUser.id()); }

    @PutMapping("/api/admin/banners/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public HomeBanner update(@PathVariable Long id, @RequestBody BannerService.BannerRequest r) { return service.save(id, r, CurrentUser.id()); }

    @GetMapping("/api/public/banners")
    public List<Map<String, Object>> live(@RequestParam(required = false) Double lat, @RequestParam(required = false) Double lng,
                                          @RequestParam(required = false) Long cityId) {
        return service.live(lat, lng, cityId, Instant.now());
    }

    @PostMapping("/api/public/banners/{id}/click")
    public ResponseEntity<Void> click(@PathVariable Long id) {
        service.click(id);
        return ResponseEntity.noContent().build();
    }
}
