package com.ridebokking.admin;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditLog;
import com.ridebokking.common.audit.AuditLogRepository;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.common.settings.SystemSetting;
import com.ridebokking.notification.Notification;
import com.ridebokking.notification.NotificationRepositories.NotificationRepository;
import com.ridebokking.notification.NotificationRepositories.NotificationTemplateRepository;
import com.ridebokking.notification.NotificationTemplate;
import com.ridebokking.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** Admin: system configuration, audit logs and notification templates. */
@RestController
@RequestMapping("/api/admin")
public class AdminSystemController {

    private final SettingsService settings;
    private final AuditLogRepository auditLogs;
    private final AuditService audit;
    private final NotificationTemplateRepository templates;
    private final NotificationRepository notifications;
    private final com.ridebokking.geo.AdminScope adminScope;
    private final com.ridebokking.auth.OtpPolicy otpPolicy;
    private final com.ridebokking.auth.AuthService auth;

    public AdminSystemController(SettingsService settings, AuditLogRepository auditLogs, AuditService audit,
                                 NotificationTemplateRepository templates, NotificationRepository notifications,
                                 com.ridebokking.geo.AdminScope adminScope, com.ridebokking.auth.OtpPolicy otpPolicy,
                                 com.ridebokking.auth.AuthService auth) {
        this.auth = auth;
        this.adminScope = adminScope;
        this.otpPolicy = otpPolicy;
        this.settings = settings;
        this.auditLogs = auditLogs;
        this.audit = audit;
        this.templates = templates;
        this.notifications = notifications;
    }

    public record SettingUpdate(@NotBlank String value, @NotBlank String reason) {}

    public record TemplateRequest(@NotBlank String code, @Pattern(regexp = "PUSH|SMS|EMAIL|IN_APP") String channel,
                                  @NotBlank String languageCode, @NotBlank @Size(max = 200) String title,
                                  @NotBlank @Size(max = 2000) String body, Boolean active, @NotBlank String reason) {}

    /** System settings hold business rules and provider choices: Super Admin only (gap: admin settings access). */
    @GetMapping("/settings")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public List<SystemSetting> settings(@RequestParam(required = false) String category) {
        return category == null || category.isBlank() ? settings.all() : settings.byCategory(category);
    }

    @PutMapping("/settings/{key}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public SystemSetting update(@PathVariable String key, @Valid @RequestBody SettingUpdate r) {
        if (com.ridebokking.auth.OtpPolicy.KEY_MODE.equals(key) && !"ENV".equalsIgnoreCase(r.value().trim())) {
            var mode = com.ridebokking.auth.OtpPolicy.parseModeOrNull(r.value());
            if (mode == null || !otpPolicy.allowedModes().contains(mode)) {
                throw com.ridebokking.common.ApiException.badRequest("OTP_MODE_NOT_ALLOWED",
                        "Allowed OTP modes here: " + otpPolicy.allowedModes());
            }
        }
        if (com.ridebokking.auth.OtpPolicy.KEY_ADMIN_TWO_STEP.equals(key) && "true".equalsIgnoreCase(r.value().trim())
                && !auth.adminCodesDeliverable()) {
            throw ApiException.badRequest("ADMIN_CODES_NOT_DELIVERABLE",
                    "Admins cannot receive codes on this server yet, so this would lock every admin out. Set up SMS first.");
        }
        if (com.ridebokking.auth.OtpPolicy.KEY_MODE.equals(key) && otpPolicy.adminTwoStep()) {
            throw ApiException.badRequest("TURN_TWO_STEP_OFF_FIRST",
                    "Turn off auth.admin_two_step_enabled before changing the OTP mode, so no admin is locked out.");
        }
        return settings.update(key, r.value(), CurrentUser.id(), r.reason());
    }

    /** Authentication and OTP policy in force (environment limits applied). Super Admin only; no secrets. */
    @GetMapping("/auth/otp-policy")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public java.util.Map<String, Object> otpPolicy() {
        return otpPolicy.describe();
    }

    @GetMapping("/audit-logs")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','SUPPORT_ADMIN')")
    public Page<AuditLog> auditLogs(@RequestParam(required = false) String entityType, @RequestParam(required = false) String entityId,
                                    @RequestParam(defaultValue = "0") int page) {
        PageRequest p = PageRequest.of(page, 50);
        if (entityType != null && !entityType.isBlank() && entityId != null && !entityId.isBlank()) {
            return auditLogs.findByEntityTypeAndEntityIdOrderByCreatedAtDesc(entityType, entityId, p);
        }
        if (entityType != null && !entityType.isBlank()) return auditLogs.findByEntityTypeOrderByCreatedAtDesc(entityType, p);
        return auditLogs.findAllByOrderByCreatedAtDesc(p);
    }

    @GetMapping("/notification-templates")
    public List<NotificationTemplate> templates() {
        return templates.findAllByOrderByCodeAscChannelAscLanguageCodeAsc();
    }

    @PostMapping("/notification-templates")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Transactional
    public NotificationTemplate createTemplate(@Valid @RequestBody TemplateRequest r) {
        NotificationTemplate t = new NotificationTemplate();
        apply(t, r);
        templates.save(t);
        audit.record(CurrentUser.id(), "TEMPLATE_CREATED", "NOTIFICATION_TEMPLATE", t.getId(), null, t.getCode() + "/" + t.getChannel() + "/" + t.getLanguageCode(), r.reason());
        return t;
    }

    @PutMapping("/notification-templates/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Transactional
    public NotificationTemplate updateTemplate(@PathVariable Long id, @Valid @RequestBody TemplateRequest r) {
        NotificationTemplate t = templates.findById(id).orElseThrow(() -> ApiException.notFound("Template"));
        String old = t.getTitle() + " | " + t.getBody();
        apply(t, r);
        audit.record(CurrentUser.id(), "TEMPLATE_UPDATED", "NOTIFICATION_TEMPLATE", id, old, t.getTitle() + " | " + t.getBody(), r.reason());
        return templates.save(t);
    }

    /** Delivery tracking: every notification with channel, provider and status. */
    @GetMapping("/notifications")
    public Page<Notification> notificationLog(@RequestParam(defaultValue = "0") int page) {
        List<Long> cities = adminScope.cityFilter(); // City Admin: only people in their cities
        if (cities != null) return notifications.findForCities(cities, PageRequest.of(page, 50));
        return notifications.findAllByOrderByCreatedAtDesc(PageRequest.of(page, 50));
    }

    private static void apply(NotificationTemplate t, TemplateRequest r) {
        t.setCode(r.code().trim().toUpperCase());
        t.setChannel(r.channel());
        t.setLanguageCode(r.languageCode());
        t.setTitle(r.title());
        t.setBody(r.body());
        if (r.active() != null) t.setActive(r.active());
    }
}
