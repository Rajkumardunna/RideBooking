package com.ridebokking.sitecontent;

import com.ridebokking.security.CurrentUser;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Website texts: public read for the customer website, and Admin > Website content (Super Admin only).
 */
@RestController
public class SiteContentController {

    private final SiteContentService service;

    public SiteContentController(SiteContentService service) {
        this.service = service;
    }

    public record SaveRequest(String body, String reason) {}
    public record ResetRequest(String reason) {}

    /** Changed texts for a language (English fallback). Short browser cache; Admin changes show within a minute. */
    @GetMapping("/api/public/site-content")
    public ResponseEntity<Map<String, Object>> publicContent(@RequestParam(required = false) String lang) {
        return ResponseEntity.ok().header("Cache-Control", "public, max-age=60").body(service.publicContent(lang));
    }

    @GetMapping("/api/admin/site-content")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, Object> adminContent(@RequestParam(required = false) String lang) { return service.adminContent(lang); }

    @PutMapping("/api/admin/site-content/{key}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, Object> save(@PathVariable String key, @RequestParam(required = false) String lang, @RequestBody SaveRequest r) {
        return service.save(key, lang, r.body(), CurrentUser.id(), r.reason());
    }

    @PostMapping("/api/admin/site-content/{key}/reset")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, Object> reset(@PathVariable String key, @RequestParam(required = false) String lang, @RequestBody(required = false) ResetRequest r) {
        return service.reset(key, lang, CurrentUser.id(), r == null ? null : r.reason());
    }
}
