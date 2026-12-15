package com.ridebokking.support;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.Refs;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.notification.ChannelSender;
import com.ridebokking.notification.NotificationService;
import com.ridebokking.support.SupportEntities.*;
import com.ridebokking.support.SupportRepositories.*;
import com.ridebokking.user.User;
import com.ridebokking.user.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Safety features: SOS incidents, trusted contacts, block and report.
 * Important: RideBooking records and alerts. It does NOT promise an emergency response.
 * The app always shows the national emergency number (setting support.emergency_number, default 112).
 */
@Service
public class SafetyService {

    public static final int MAX_TRUSTED_CONTACTS = 5;
    public static final Set<String> RIDE_TYPES = Set.of("BUS", "FRIENDLY_RIDE", "LOCAL_RIDE");

    /** Ratings and trip sharing say LOCAL / FRIENDLY; safety records use the long names. Accept both. */
    static String canonicalRideType(String rideType) {
        if (rideType == null || rideType.isBlank()) return null;
        String t = rideType.trim().toUpperCase();
        String c = switch (t) { case "LOCAL" -> "LOCAL_RIDE"; case "FRIENDLY" -> "FRIENDLY_RIDE"; default -> t; };
        if (!RIDE_TYPES.contains(c)) throw ApiException.badRequest("INVALID_RIDE_TYPE", "Unknown ride type");
        return c;
    }
    public static final Set<String> REPORT_REASONS = Set.of("UNSAFE_DRIVING", "RUDE_BEHAVIOUR", "HARASSMENT", "FRAUD", "NO_SHOW", "OTHER");
    public static final Set<String> REVIEW_STATUSES = Set.of("REVIEWED", "ACTION_TAKEN", "DISMISSED");

    private final TrustedContactRepository contacts;
    private final SosIncidentRepository incidents;
    private final SosContactAlertRepository alerts;
    private final UserBlockRepository blocks;
    private final UserReportRepository reports;
    private final UserRepository users;
    private final NotificationService notifications;
    private final AuditService audit;
    private final SettingsService settings;
    private final ChannelSender smsSender;
    private final com.ridebokking.realtime.RealtimePublisher realtime;

    public SafetyService(TrustedContactRepository contacts, SosIncidentRepository incidents, SosContactAlertRepository alerts,
                         UserBlockRepository blocks, UserReportRepository reports, UserRepository users,
                         NotificationService notifications, AuditService audit, SettingsService settings,
                         List<ChannelSender> senders, com.ridebokking.realtime.RealtimePublisher realtime) {
        this.realtime = realtime;
        this.contacts = contacts;
        this.incidents = incidents;
        this.alerts = alerts;
        this.blocks = blocks;
        this.reports = reports;
        this.users = users;
        this.notifications = notifications;
        this.audit = audit;
        this.settings = settings;
        this.smsSender = senders.stream().filter(s -> "SMS".equals(s.channel())).findFirst().orElse(null);
    }

    // ---------------- Trusted contacts ----------------

    public List<TrustedContact> contacts(Long userId) { return contacts.findByUserIdOrderByCreatedAtAsc(userId); }

    @Transactional
    public TrustedContact addContact(Long userId, String name, String phone, String relation) {
        if (contacts.countByUserId(userId) >= MAX_TRUSTED_CONTACTS) {
            throw ApiException.badRequest("TRUSTED_CONTACT_LIMIT", "You can add up to " + MAX_TRUSTED_CONTACTS + " trusted contacts");
        }
        if (contacts.existsByUserIdAndPhone(userId, phone)) throw ApiException.conflict("CONTACT_EXISTS", "This contact is already added");
        TrustedContact c = new TrustedContact();
        c.setUserId(userId);
        c.setName(name.trim());
        c.setPhone(phone);
        c.setRelation(relation);
        return contacts.save(c);
    }

    @Transactional
    public void removeContact(Long userId, Long contactId) {
        TrustedContact c = contacts.findById(contactId).filter(x -> x.getUserId().equals(userId))
                .orElseThrow(() -> ApiException.notFound("Contact"));
        contacts.delete(c);
    }

    // ---------------- SOS ----------------

    public record SosResult(SosIncident incident, List<SosContactAlert> contactAlerts, String emergencyNumber, String noticeKey) {}

    @Transactional
    public SosResult raiseSos(Long userId, String rideType, Long rideId, BigDecimal lat, BigDecimal lng, String message) {
        rideType = canonicalRideType(rideType);
        User user = users.findById(userId).orElseThrow(() -> ApiException.unauthorized("Please log in"));
        SosIncident s = new SosIncident();
        s.setIncidentRef(Refs.next("SOS", 8));
        s.setUserId(userId);
        s.setRideType(rideType);
        s.setRideId(rideId);
        s.setLatitude(lat.setScale(6, RoundingMode.HALF_UP));
        s.setLongitude(lng.setScale(6, RoundingMode.HALF_UP));
        s.setMessage(message);
        incidents.save(s);

        String mapLink = "https://maps.google.com/?q=" + s.getLatitude().toPlainString() + "," + s.getLongitude().toPlainString();
        String text = user.getFullName() + " pressed SOS on RideBooking. Location: " + mapLink
                + (rideType == null ? "" : " (" + rideType + " " + rideId + ")") + ". Please call them. Emergency: " + emergencyNumber();
        for (TrustedContact c : contacts.findByUserIdOrderByCreatedAtAsc(userId)) {
            SosContactAlert a = new SosContactAlert();
            a.setIncidentId(s.getId());
            a.setContactName(c.getName());
            a.setContactPhone(c.getPhone());
            a.setChannel("SMS");
            if (smsSender == null) {
                a.setStatus("FAILED");
                a.setFailureReason("No SMS provider configured");
            } else {
                a.setProvider(smsSender.providerName());
                try {
                    User target = new User(); // contact is not an app user; only the phone is used
                    target.setPhone(c.getPhone());
                    target.setFullName(c.getName());
                    smsSender.send(target, "SOS alert", text);
                    // Log-only test sender: nothing reached the contact, so do not report SENT (gap C7).
                    a.setStatus(NotificationService.TEST_PROVIDER.equals(smsSender.providerName()) ? "TEST_ONLY" : "SENT");
                } catch (RuntimeException e) {
                    a.setStatus("FAILED");
                    a.setFailureReason(e.getMessage());
                }
            }
            alerts.save(a);
        }
        notifications.notify(userId, "SOS_ALERT", Map.of("message", "SOS " + s.getIncidentRef()
                + " recorded. Trusted contacts alerted. If you are in danger call " + emergencyNumber() + "."), "SOS alert", "SOS recorded");
        audit.record(userId, "SOS_RAISED", "SOS", s.getId(), null, s.getIncidentRef(), message);
        publishSos("SOS_RAISED", s);
        return new SosResult(s, alerts.findByIncidentIdOrderByIdAsc(s.getId()), emergencyNumber(), "sos.notice");
    }

    @Transactional
    public SosIncident updateLocation(Long userId, Long id, BigDecimal lat, BigDecimal lng) {
        SosIncident s = ownIncident(userId, id);
        if ("RESOLVED".equals(s.getStatus())) throw ApiException.conflict("SOS_CLOSED", "This SOS is already closed");
        s.setLatitude(lat.setScale(6, RoundingMode.HALF_UP));
        s.setLongitude(lng.setScale(6, RoundingMode.HALF_UP));
        s.setLastLocationAt(Instant.now());
        return incidents.save(s);
    }

    /** The user says they are safe now. */
    @Transactional
    public SosIncident markSafe(Long userId, Long id) {
        SosIncident s = ownIncident(userId, id);
        if (!"RESOLVED".equals(s.getStatus())) {
            String old = s.getStatus();
            s.setStatus("RESOLVED");
            s.setResolvedBy(userId);
            s.setResolvedAt(Instant.now());
            s.setResolutionNote("User marked safe");
            audit.record(userId, "SOS_MARKED_SAFE", "SOS", id, old, "RESOLVED", null);
            publishSos("SOS_RESOLVED", s);
        }
        return incidents.save(s);
    }

    @Transactional
    public SosIncident acknowledge(Long id, Long adminId, String note) {
        SosIncident s = incidents.findById(id).orElseThrow(() -> ApiException.notFound("SOS incident"));
        if (!"OPEN".equals(s.getStatus())) throw ApiException.conflict("SOS_NOT_OPEN", "This SOS is already " + s.getStatus());
        s.setStatus("ACKNOWLEDGED");
        s.setAcknowledgedBy(adminId);
        s.setAcknowledgedAt(Instant.now());
        audit.record(adminId, "SOS_ACKNOWLEDGED", "SOS", id, "OPEN", "ACKNOWLEDGED", note);
        publishSos("SOS_ACKNOWLEDGED", s);
        notifications.notify(s.getUserId(), "SOS_ALERT", Map.of("message", "Support team has seen your SOS " + s.getIncidentRef()
                + ". If you are in danger call " + emergencyNumber() + "."), "SOS alert", "Support has seen your SOS");
        return incidents.save(s);
    }

    @Transactional
    public SosIncident resolve(Long id, Long adminId, String note) {
        if (note == null || note.isBlank()) throw ApiException.badRequest("NOTE_REQUIRED", "Please write what was done");
        SosIncident s = incidents.findById(id).orElseThrow(() -> ApiException.notFound("SOS incident"));
        if ("RESOLVED".equals(s.getStatus())) throw ApiException.conflict("SOS_CLOSED", "This SOS is already closed");
        String old = s.getStatus();
        s.setStatus("RESOLVED");
        s.setResolvedBy(adminId);
        s.setResolvedAt(Instant.now());
        s.setResolutionNote(note.trim());
        audit.record(adminId, "SOS_RESOLVED", "SOS", id, old, "RESOLVED", note);
        publishSos("SOS_RESOLVED", s);
        return incidents.save(s);
    }

    /**
     * Live signal to staff SOS screens (/topic/admin/sos, admins only; see WebSocketAuthorization). It carries no
     * personal data: the screen reloads the list through the city-scoped REST API. The user also gets the update
     * on their own queue (/user/queue/sos).
     */
    private void publishSos(String type, SosIncident s) {
        Map<String, Object> event = Map.of("type", type, "incidentId", s.getId(), "status", s.getStatus(), "at", Instant.now().toString());
        realtime.publishToTopic("admin/sos", event);
        realtime.publishToUser(s.getUserId(), "sos", event);
    }

    public List<SosContactAlert> alertsFor(Long incidentId) { return alerts.findByIncidentIdOrderByIdAsc(incidentId); }

    public String emergencyNumber() { return settings.getString("support.emergency_number", "112"); }

    private SosIncident ownIncident(Long userId, Long id) {
        return incidents.findById(id).filter(s -> s.getUserId().equals(userId)).orElseThrow(() -> ApiException.notFound("SOS incident"));
    }

    // ---------------- Block and report ----------------

    /** Other modules (matching, carpool requests) call this to keep blocked users apart. */
    public boolean isBlocked(Long a, Long b) {
        return a != null && b != null && blocks.blockedEitherWay(a, b);
    }

    @Transactional
    public UserBlock block(Long blocker, Long blocked, String reason) {
        if (blocker.equals(blocked)) throw ApiException.badRequest("SELF_ACTION", "You cannot block yourself");
        users.findById(blocked).orElseThrow(() -> ApiException.notFound("User"));
        return blocks.findByBlockerIdAndBlockedId(blocker, blocked).orElseGet(() -> {
            UserBlock b = new UserBlock();
            b.setBlockerId(blocker);
            b.setBlockedId(blocked);
            b.setReason(reason);
            return blocks.save(b);
        });
    }

    @Transactional
    public void unblock(Long blocker, Long blocked) {
        blocks.findByBlockerIdAndBlockedId(blocker, blocked).ifPresent(blocks::delete);
    }

    public List<UserBlock> blocksOf(Long blocker) { return blocks.findByBlockerIdOrderByCreatedAtDesc(blocker); }

    @Transactional
    public UserReport report(Long reporter, Long reported, String rideType, Long rideId, String reason, String details) {
        if (reporter.equals(reported)) throw ApiException.badRequest("SELF_ACTION", "You cannot report yourself");
        users.findById(reported).orElseThrow(() -> ApiException.notFound("User"));
        rideType = canonicalRideType(rideType);
        String r = reason == null ? "OTHER" : reason.toUpperCase();
        if (!REPORT_REASONS.contains(r)) throw ApiException.badRequest("INVALID_REASON", "Unknown reason");
        UserReport rep = new UserReport();
        rep.setReporterId(reporter);
        rep.setReportedId(reported);
        rep.setRideType(rideType);
        rep.setRideId(rideId);
        rep.setReason(r);
        rep.setDetails(details);
        return reports.save(rep);
    }

    public List<UserReport> reportsBy(Long reporter) { return reports.findByReporterIdOrderByCreatedAtDesc(reporter); }

    @Transactional
    public UserReport review(Long id, String status, String note, Long adminId) {
        String st = status == null ? "" : status.toUpperCase();
        if (!REVIEW_STATUSES.contains(st)) throw ApiException.badRequest("INVALID_STATUS", "Status must be REVIEWED, ACTION_TAKEN or DISMISSED");
        if (note == null || note.isBlank()) throw ApiException.badRequest("NOTE_REQUIRED", "Please write a review note");
        UserReport r = reports.findById(id).orElseThrow(() -> ApiException.notFound("Report"));
        String old = r.getStatus();
        r.setStatus(st);
        r.setReviewNote(note.trim());
        r.setReviewedBy(adminId);
        r.setReviewedAt(Instant.now());
        audit.record(adminId, "USER_REPORT_REVIEWED", "USER_REPORT", id, old, st, note);
        return reports.save(r);
    }

    public long openReportsAgainst(Long userId) { return reports.countByReportedIdAndStatusNot(userId, "DISMISSED"); }
}
