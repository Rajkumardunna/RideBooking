package com.ridebokking.support;

import com.ridebokking.auth.AuthDtos;
import com.ridebokking.common.ApiException;
import com.ridebokking.geo.AdminScope;
import com.ridebokking.security.CurrentUser;
import com.ridebokking.support.SafetyService.SosResult;
import com.ridebokking.support.SupportEntities.*;
import com.ridebokking.support.SupportRepositories.SosIncidentRepository;
import com.ridebokking.support.SupportRepositories.UserReportRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Safety APIs: SOS, trusted contacts, block, report (user side and admin side). */
@RestController
public class SafetyController {

    private final SafetyService service;
    private final SosIncidentRepository incidents;
    private final UserReportRepository reports;
    private final AdminScope scope;

    public SafetyController(SafetyService service, SosIncidentRepository incidents, UserReportRepository reports, AdminScope scope) {
        this.service = service;
        this.incidents = incidents;
        this.reports = reports;
        this.scope = scope;
    }

    public record ContactRequest(@NotBlank @Size(max = 80) String name,
                                 @NotBlank @Pattern(regexp = AuthDtos.PHONE_REGEX, message = "Enter a valid 10-digit mobile number") String phone,
                                 @Size(max = 40) String relation) {}
    public record SosRequest(String rideType, Long rideId,
                             @NotNull @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
                             @NotNull @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude,
                             @Size(max = 500) String message) {}
    public record LocationRequest(@NotNull @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
                                  @NotNull @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude) {}
    public record BlockRequest(@NotNull Long userId, @Size(max = 300) String reason) {}
    public record ReportRequest(@NotNull Long reportedUserId, String rideType, Long rideId, @NotBlank String reason,
                                @Size(max = 2000) String details) {}
    public record NoteRequest(@Size(max = 1000) String note) {}
    public record ReviewRequest(@NotBlank String status, @NotBlank @Size(max = 1000) String note) {}

    // ---------- Trusted contacts ----------

    @GetMapping("/api/safety/trusted-contacts")
    public List<TrustedContact> contacts() { return service.contacts(CurrentUser.id()); }

    @PostMapping("/api/safety/trusted-contacts")
    public TrustedContact addContact(@Valid @RequestBody ContactRequest r) {
        return service.addContact(CurrentUser.id(), r.name(), r.phone(), r.relation());
    }

    @DeleteMapping("/api/safety/trusted-contacts/{id}")
    public Map<String, Boolean> removeContact(@PathVariable Long id) {
        service.removeContact(CurrentUser.id(), id);
        return Map.of("ok", true);
    }

    // ---------- SOS (user) ----------

    @PostMapping("/api/sos")
    public SosResult raise(@Valid @RequestBody SosRequest r) {
        return service.raiseSos(CurrentUser.id(), r.rideType(), r.rideId(), r.latitude(), r.longitude(), r.message());
    }

    @GetMapping("/api/sos")
    public List<SosIncident> mine() { return incidents.findByUserIdOrderByCreatedAtDesc(CurrentUser.id()); }

    @PostMapping("/api/sos/{id}/location")
    public SosIncident location(@PathVariable Long id, @Valid @RequestBody LocationRequest r) {
        return service.updateLocation(CurrentUser.id(), id, r.latitude(), r.longitude());
    }

    @PostMapping("/api/sos/{id}/safe")
    public SosIncident safe(@PathVariable Long id) { return service.markSafe(CurrentUser.id(), id); }

    // ---------- Block / report (user) ----------

    @GetMapping("/api/safety/blocks")
    public List<UserBlock> blocks() { return service.blocksOf(CurrentUser.id()); }

    @PostMapping("/api/safety/blocks")
    public UserBlock block(@Valid @RequestBody BlockRequest r) { return service.block(CurrentUser.id(), r.userId(), r.reason()); }

    @DeleteMapping("/api/safety/blocks/{userId}")
    public Map<String, Boolean> unblock(@PathVariable Long userId) {
        service.unblock(CurrentUser.id(), userId);
        return Map.of("ok", true);
    }

    @PostMapping("/api/safety/reports")
    public UserReport report(@Valid @RequestBody ReportRequest r) {
        return service.report(CurrentUser.id(), r.reportedUserId(), r.rideType(), r.rideId(), r.reason(), r.details());
    }

    @GetMapping("/api/safety/reports")
    public List<UserReport> myReports() { return service.reportsBy(CurrentUser.id()); }

    // ---------- Admin: SOS management ----------

    @GetMapping("/api/admin/sos")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    public Page<SosIncident> sosList(@RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page) {
        return incidents.search(status == null || status.isBlank() ? null : status.toUpperCase(),
                !scope.isCityLimited(), scope.queryCities(), PageRequest.of(page, 50));
    }

    @GetMapping("/api/admin/sos/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    public Map<String, Object> sosGet(@PathVariable Long id) {
        SosIncident s = incidents.findById(id).orElseThrow(() -> ApiException.notFound("SOS incident"));
        scope.checkUser(s.getUserId());
        return Map.of("incident", s, "contactAlerts", service.alertsFor(id));
    }

    @PostMapping("/api/admin/sos/{id}/acknowledge")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    public SosIncident acknowledge(@PathVariable Long id, @Valid @RequestBody NoteRequest r) {
        checkSos(id);
        return service.acknowledge(id, CurrentUser.id(), r.note());
    }

    @PostMapping("/api/admin/sos/{id}/resolve")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    public SosIncident resolve(@PathVariable Long id, @Valid @RequestBody NoteRequest r) {
        checkSos(id);
        return service.resolve(id, CurrentUser.id(), r.note());
    }

    // ---------- Admin: user reports ----------

    @GetMapping("/api/admin/safety/reports")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    public Page<UserReport> reportList(@RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page) {
        return reports.search(status == null || status.isBlank() ? null : status.toUpperCase(),
                !scope.isCityLimited(), scope.queryCities(), PageRequest.of(page, 50));
    }

    @PostMapping("/api/admin/safety/reports/{id}/review")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    public UserReport review(@PathVariable Long id, @Valid @RequestBody ReviewRequest r) {
        if (scope.isCityLimited()) {
            UserReport rep = reports.findById(id).orElseThrow(() -> ApiException.notFound("Report"));
            scope.checkAnyUser(rep.getReporterId(), rep.getReportedId());
        }
        return service.review(id, r.status(), r.note(), CurrentUser.id());
    }

    /** City-limited Support Admin: only SOS of people in their cities. */
    private void checkSos(Long id) {
        if (!scope.isCityLimited()) return;
        scope.checkUser(incidents.findById(id).orElseThrow(() -> ApiException.notFound("SOS incident")).getUserId());
    }
}
