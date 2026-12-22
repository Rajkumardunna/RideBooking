package com.ridebokking.ads;

import com.ridebokking.security.CurrentUser;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * "Promote my business" (signed-in users, /api/ads), public plans and ad photos (/api/public/...),
 * and Super Admin review: plans, payment check, approve/reject, refunds (/api/admin/ad-...).
 */
@RestController
public class AdvertiserAdController {

    private final AdvertiserAdService service;
    private final AdImageStorage storage;
    private final AdVideos videos;
    private final AdUploads uploads;

    public AdvertiserAdController(AdvertiserAdService service, AdImageStorage storage, AdVideos videos, AdUploads uploads) {
        this.uploads = uploads;
        this.service = service;
        this.storage = storage;
        this.videos = videos;
    }

    public record ReasonRequest(String reason) {}

    // ---------------------------------------------------------------- public

    @GetMapping("/api/public/ad-plans")
    public Map<String, Object> plans() { return service.publicInfo(); }

    @GetMapping("/api/public/ad-images/{name}")
    public ResponseEntity<byte[]> image(@PathVariable String name) {
        byte[] data = storage.image(name);
        return ResponseEntity.ok().header("Cache-Control", "public, max-age=604800, immutable")
                .contentType(MediaType.parseMediaType(AdImageStorage.contentType(name))).body(data);
    }

    /** Uploaded ad video. Range requests are answered (phones and Safari ask for parts); browsers keep it 7 days. */
    @GetMapping("/api/public/ad-videos/{name}")
    public ResponseEntity<Resource> video(@PathVariable String name) {
        byte[] data = videos.read(name);
        return ResponseEntity.ok().header("Cache-Control", "public, max-age=604800, immutable")
                .contentType(MediaType.parseMediaType("video/mp4")).body(new ByteArrayResource(data));
    }

    // ---------------------------------------------------------------- advertiser (any signed-in user)

    /** Upload an ad video (MP4, size and seconds from Admin settings). Returns {"url": "/api/public/ad-videos/..."}. */
    @PostMapping(value = "/api/ads/videos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, String> uploadVideo(@RequestParam("file") MultipartFile file) {
        return Map.of("url", uploads.save(CurrentUser.id(), AdVideos.FOLDER, file.getSize(), () -> videos.save(file)));
    }

    /** Upload an ad photo (advertisers and Admin). Returns {"url": "/api/public/ad-images/..."}. */
    @PostMapping(value = "/api/ads/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, String> uploadImage(@RequestParam("file") MultipartFile file) {
        return Map.of("url", uploads.save(CurrentUser.id(), AdImageStorage.IMAGES, file.getSize(), () -> storage.saveImage(file)));
    }

    @PostMapping("/api/ads")
    public Map<String, Object> create(@RequestBody AdvertiserAdService.CreateRequest r) { return service.create(CurrentUser.id(), r); }

    @GetMapping("/api/ads/mine")
    public List<Map<String, Object>> mine() { return service.mine(CurrentUser.id()); }

    @GetMapping("/api/ads/{id}")
    public Map<String, Object> one(@PathVariable Long id) { return service.mineOne(CurrentUser.id(), id); }

    @PutMapping("/api/ads/{id}")
    public Map<String, Object> update(@PathVariable Long id, @RequestBody AdvertiserAdService.UpdateRequest r) { return service.update(CurrentUser.id(), id, r); }

    @GetMapping("/api/ads/{id}/payment")
    public Map<String, Object> payment(@PathVariable Long id) { return service.payment(CurrentUser.id(), id); }

    @GetMapping(value = "/api/ads/{id}/payment-qr.png", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> paymentQr(@PathVariable Long id) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").contentType(MediaType.IMAGE_PNG).body(service.paymentQr(CurrentUser.id(), id));
    }

    @PostMapping("/api/ads/{id}/paid")
    public Map<String, Object> paid(@PathVariable Long id, @RequestBody(required = false) AdvertiserAdService.PaidRequest r) {
        return service.markPaid(CurrentUser.id(), id, r);
    }

    @PostMapping(value = "/api/ads/{id}/payment-proof", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> proof(@PathVariable Long id, @RequestParam("file") MultipartFile file) {
        return service.saveProof(CurrentUser.id(), id, file);
    }

    // ---------------------------------------------------------------- Super Admin

    @GetMapping("/api/admin/ad-plans")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public List<AdPlan> allPlans() { return service.allPlans(); }

    @PostMapping("/api/admin/ad-plans")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public AdPlan createPlan(@RequestBody AdvertiserAdService.PlanRequest r) { return service.savePlan(null, r, CurrentUser.id()); }

    @PutMapping("/api/admin/ad-plans/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public AdPlan updatePlan(@PathVariable Long id, @RequestBody AdvertiserAdService.PlanRequest r) { return service.savePlan(id, r, CurrentUser.id()); }

    @GetMapping("/api/admin/ad-requests")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, Object> requests(@RequestParam(required = false) String filter) { return service.adminList(filter); }

    @PostMapping("/api/admin/ad-requests/{id}/confirm-payment")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, Object> confirm(@PathVariable Long id, @RequestBody(required = false) ReasonRequest r) {
        return service.confirmPayment(id, CurrentUser.id(), r == null ? null : r.reason());
    }

    @PostMapping("/api/admin/ad-requests/{id}/reject-payment")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, Object> rejectPayment(@PathVariable Long id, @RequestBody ReasonRequest r) {
        return service.rejectPayment(id, CurrentUser.id(), r.reason());
    }

    @PostMapping("/api/admin/ad-requests/{id}/approve")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, Object> approve(@PathVariable Long id) { return service.approve(id, CurrentUser.id()); }

    @PostMapping("/api/admin/ad-requests/{id}/reject")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, Object> reject(@PathVariable Long id, @RequestBody ReasonRequest r) { return service.reject(id, CurrentUser.id(), r.reason()); }

    @PostMapping("/api/admin/ad-requests/{id}/approve-edit")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, Object> approveEdit(@PathVariable Long id) { return service.approveEdit(id, CurrentUser.id()); }

    @PostMapping("/api/admin/ad-requests/{id}/reject-edit")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, Object> rejectEdit(@PathVariable Long id, @RequestBody ReasonRequest r) { return service.rejectEdit(id, CurrentUser.id(), r.reason()); }

    @PostMapping("/api/admin/ad-requests/{id}/refunded")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public Map<String, Object> refunded(@PathVariable Long id, @RequestBody(required = false) ReasonRequest r) {
        return service.markRefunded(id, CurrentUser.id(), r == null ? null : r.reason());
    }

    @GetMapping("/api/admin/ad-requests/{id}/payment-proof")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<byte[]> adminProof(@PathVariable Long id) {
        byte[] data = service.proof(id);
        String name = service.proofName(id);
        return ResponseEntity.ok().header("Cache-Control", "no-store").contentType(MediaType.parseMediaType(AdImageStorage.contentType(name))).body(data);
    }
}
