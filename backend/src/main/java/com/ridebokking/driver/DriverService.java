package com.ridebokking.driver;

import com.ridebokking.auth.AuthService;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.driver.DriverRepositories.*;
import com.ridebokking.geo.AdminScope;
import com.ridebokking.geo.GeoRepositories.CityRepository;
import com.ridebokking.notification.NotificationService;
import com.ridebokking.user.Role;
import com.ridebokking.user.User;
import com.ridebokking.user.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * Driver onboarding and verification.
 * Rules:
 *  - Any customer can start driver mode. The DRIVER role is given ONLY when Admin approves the driver.
 *  - Driver approval needs a valid IDENTITY and DRIVING_LICENCE document.
 *  - Each vehicle is approved separately and needs VEHICLE_RC + INSURANCE (+ PERMIT / FITNESS for the
 *    vehicle types listed in Admin settings).
 */
@Service
public class DriverService {

    private static final Logger log = LoggerFactory.getLogger(DriverService.class);
    public static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final DriverProfileRepository profiles;
    private final VehicleRepository vehicles;
    private final VerificationDocumentRepository docs;
    private final UserRepository users;
    private final CityRepository cities;
    private final DocumentStorage storage;
    private final SubscriptionService subscriptions;
    private final SettingsService settings;
    private final AuditService audit;
    private final NotificationService notifications;
    private final AdminScope scope;
    private final ObjectProvider<DriverLocationListener> locationListeners;

    public DriverService(DriverProfileRepository profiles, VehicleRepository vehicles, VerificationDocumentRepository docs,
                         UserRepository users, CityRepository cities, DocumentStorage storage, SubscriptionService subscriptions,
                         SettingsService settings, AuditService audit, NotificationService notifications, AdminScope scope,
                         ObjectProvider<DriverLocationListener> locationListeners) {
        this.profiles = profiles;
        this.vehicles = vehicles;
        this.docs = docs;
        this.users = users;
        this.cities = cities;
        this.storage = storage;
        this.subscriptions = subscriptions;
        this.settings = settings;
        this.audit = audit;
        this.notifications = notifications;
        this.scope = scope;
        this.locationListeners = locationListeners;
    }

    public record ProfileView(DriverProfile profile, String fullName, String phone, List<Vehicle> vehicles,
                              List<VerificationDocument> documents, List<String> missing, DriverSubscription activeSubscription,
                              List<DocRequirement> requirements) {}

    /**
     * One required document and where it stands. "missing" (above) lists types without a valid approved document,
     * which also includes documents still waiting for review; the app uses this list to show the real state.
     * state: NOT_UPLOADED, PENDING_REVIEW, APPROVED, REJECTED, RESUBMIT (more information asked), EXPIRED.
     */
    public record DocRequirement(String ownerType, Long ownerId, String docType, String state, Long documentId, String note,
                                 LocalDate expiresOn) {}

    static final List<String> DRIVER_DOC_ORDER = List.of("IDENTITY", "DRIVING_LICENCE");

    // ------------------------------------------------------------------ driver side

    public DriverProfile profileOrThrow(Long userId) {
        return profiles.findById(userId).orElseThrow(() -> ApiException.badRequest("NOT_A_DRIVER", "Please start driver registration first"));
    }

    @Transactional
    public DriverProfile start(Long userId, Long cityId) {
        if (cityId == null || cities.findById(cityId).isEmpty()) throw ApiException.badRequest("CITY_REQUIRED", "Please choose your city");
        DriverProfile p = profiles.findById(userId).orElseGet(() -> { DriverProfile n = new DriverProfile(); n.setUserId(userId); return n; });
        if (!DriverProfile.APPROVED.equals(p.getStatus()) && !DriverProfile.SUSPENDED.equals(p.getStatus())) p.setCityId(cityId);
        p.setUpdatedAt(Instant.now());
        return profiles.save(p);
    }

    public ProfileView view(Long userId) {
        DriverProfile p = profileOrThrow(userId);
        User u = users.findById(userId).orElseThrow();
        List<VerificationDocument> all = new ArrayList<>(docs.findByUserIdOrderByCreatedAtDesc(userId));
        return new ProfileView(p, u.getFullName(), u.getPhone(), vehicles.findByOwnerUserIdOrderByCreatedAtDesc(userId), all,
                missingForDriver(userId), subscriptions.active(userId).orElse(null), requirements(userId));
    }

    /** Status of every document the driver and each of their vehicles need. */
    public List<DocRequirement> requirements(Long userId) {
        LocalDate today = LocalDate.now(IST);
        List<DocRequirement> out = new ArrayList<>();
        List<VerificationDocument> mine = docs.findByOwnerTypeAndOwnerIdOrderByCreatedAtDesc("DRIVER", userId);
        for (String t : DRIVER_DOC_ORDER) out.add(requirement("DRIVER", userId, t, mine, today));
        for (Vehicle v : vehicles.findByOwnerUserIdOrderByCreatedAtDesc(userId)) {
            List<VerificationDocument> vd = docs.findByOwnerTypeAndOwnerIdOrderByCreatedAtDesc("VEHICLE", v.getId());
            for (String t : neededForVehicle(v)) out.add(requirement("VEHICLE", v.getId(), t, vd, today));
        }
        return out;
    }

    static DocRequirement requirement(String ownerType, Long ownerId, String type, List<VerificationDocument> newestFirst, LocalDate today) {
        VerificationDocument d = newestFirst.stream()
                .filter(x -> type.equals(x.getDocType()) && !"REPLACED".equals(x.getStatus())).findFirst().orElse(null);
        if (d == null) return new DocRequirement(ownerType, ownerId, type, "NOT_UPLOADED", null, null, null);
        String state = switch (d.getStatus()) {
            case "SUBMITTED" -> "PENDING_REVIEW";
            case "APPROVED" -> d.isValidOn(today) ? "APPROVED" : "EXPIRED";
            case "REJECTED" -> "REJECTED";
            case "MORE_INFO" -> "RESUBMIT";
            default -> d.getStatus();
        };
        return new DocRequirement(ownerType, ownerId, type, state, d.getId(), d.getReviewNote(), d.getExpiresOn());
    }

    @Transactional
    public Vehicle addVehicle(Long userId, String type, String reg, String make, String model, String color, int seats) {
        profileOrThrow(userId);
        if (!Vehicle.TYPES.contains(type)) throw ApiException.badRequest("INVALID_VEHICLE_TYPE", "Vehicle type must be BIKE, AUTO, CAB or CAR");
        String regNo = reg == null ? "" : reg.replaceAll("[\\s-]", "").toUpperCase();
        if (!regNo.matches("[A-Z]{2}[0-9]{1,2}[A-Z]{0,3}[0-9]{1,4}")) throw ApiException.badRequest("INVALID_REGISTRATION", "Enter a valid registration number, for example TS09AB1234");
        if (vehicles.findByRegistrationNumber(regNo).isPresent()) throw ApiException.conflict("VEHICLE_EXISTS", "This vehicle is already registered");
        int maxSeats = switch (type) { case "BIKE" -> 2; case "AUTO" -> 4; default -> 8; };
        if (seats < 1 || seats > maxSeats) throw ApiException.badRequest("INVALID_SEATS", "Seats must be between 1 and " + maxSeats);
        Vehicle v = new Vehicle();
        v.setOwnerUserId(userId);
        v.setVehicleType(type);
        v.setRegistrationNumber(regNo);
        v.setMake(make);
        v.setModel(model);
        v.setColor(color);
        v.setSeats(seats);
        return vehicles.save(v);
    }

    @Transactional
    public VerificationDocument upload(Long userId, String ownerType, Long vehicleId, String docType, String docNumber,
                                       LocalDate expiresOn, MultipartFile file) {
        profileOrThrow(userId);
        Long ownerId;
        if ("DRIVER".equals(ownerType)) {
            if (!VerificationDocument.DRIVER_TYPES.contains(docType)) throw ApiException.badRequest("INVALID_DOC_TYPE", "Driver documents: IDENTITY or DRIVING_LICENCE");
            ownerId = userId;
        } else if ("VEHICLE".equals(ownerType)) {
            if (!VerificationDocument.VEHICLE_TYPES.contains(docType)) throw ApiException.badRequest("INVALID_DOC_TYPE", "Vehicle documents: VEHICLE_RC, INSURANCE, PERMIT or FITNESS");
            Vehicle v = vehicles.findById(vehicleId == null ? -1 : vehicleId).filter(x -> x.getOwnerUserId().equals(userId))
                    .orElseThrow(() -> ApiException.notFound("Vehicle"));
            ownerId = v.getId();
        } else {
            throw ApiException.badRequest("INVALID_OWNER_TYPE", "ownerType must be DRIVER or VEHICLE");
        }
        if (expiresOn != null && expiresOn.isBefore(LocalDate.now(IST))) throw ApiException.badRequest("DOC_EXPIRED", "This document has already expired");
        if (!"IDENTITY".equals(docType) && expiresOn == null) throw ApiException.badRequest("EXPIRY_REQUIRED", "Please enter the expiry date of this document");
        DocumentStorage.Stored s = storage.store(file);
        // An older document of the same type that is not approved is replaced (resubmission).
        for (VerificationDocument old : docs.findByOwnerTypeAndOwnerIdAndDocTypeAndStatusIn(ownerType, ownerId, docType, List.of("SUBMITTED", "REJECTED", "MORE_INFO", "EXPIRED"))) {
            old.setStatus("REPLACED");
            docs.save(old);
        }
        VerificationDocument d = new VerificationDocument();
        d.setOwnerType(ownerType);
        d.setOwnerId(ownerId);
        d.setUserId(userId);
        d.setDocType(docType);
        d.setDocNumber(docNumber == null ? null : docNumber.trim());
        d.setStoredName(s.storedName());
        d.setOriginalName(file.getOriginalFilename() == null ? null : file.getOriginalFilename().replaceAll("[^A-Za-z0-9._ -]", "_"));
        d.setContentType(s.contentType());
        d.setFileSize(s.size());
        d.setExpiresOn(expiresOn);
        return docs.save(d);
    }

    /** Driver sends (or resends) the application for review. */
    @Transactional
    public DriverProfile submit(Long userId) {
        DriverProfile p = profileOrThrow(userId);
        if (DriverProfile.APPROVED.equals(p.getStatus()) || DriverProfile.SUSPENDED.equals(p.getStatus())) {
            throw ApiException.conflict("ALREADY_REVIEWED", "Your driver account is already " + p.getStatus().toLowerCase());
        }
        for (String t : VerificationDocument.DRIVER_TYPES) {
            if (docs.findByOwnerTypeAndOwnerIdAndDocTypeAndStatusIn("DRIVER", userId, t, List.of("SUBMITTED", "APPROVED")).isEmpty()) {
                throw ApiException.badRequest("DOCUMENTS_MISSING", "Please upload your " + t.replace('_', ' ').toLowerCase());
            }
        }
        if (settings.getBool("driver.signup.vehicle_required", true)) requireVehicleWithPapers(userId);
        p.setStatus(DriverProfile.PENDING);
        p.setSubmittedAt(Instant.now());
        p.setUpdatedAt(Instant.now());
        return profiles.save(p);
    }

    /** One vehicle with all its papers uploaded is enough; others can be finished later. */
    private void requireVehicleWithPapers(Long userId) {
        List<Vehicle> mine = vehicles.findByOwnerUserIdOrderByCreatedAtDesc(userId);
        if (mine.isEmpty()) throw ApiException.badRequest("VEHICLE_MISSING", "Please add your vehicle first, then upload its papers");
        List<DocRequirement> open = requirements(userId).stream()
                .filter(r -> "VEHICLE".equals(r.ownerType()) && !Set.of("PENDING_REVIEW", "APPROVED").contains(r.state())).toList();
        if (mine.stream().anyMatch(v -> open.stream().noneMatch(r -> r.ownerId().equals(v.getId())))) return;
        Vehicle newest = mine.get(0);
        String type = open.stream().filter(r -> r.ownerId().equals(newest.getId())).findFirst().orElseThrow().docType();
        throw ApiException.badRequest("DOCUMENTS_MISSING", "Please upload the " + type.replace("VEHICLE_RC", "RC").toLowerCase().replace("rc", "RC")
                + " of " + newest.getRegistrationNumber());
    }

    public VerificationDocument documentForDownload(Long docId, Long callerId, boolean isAdmin) {
        VerificationDocument d = docs.findById(docId).orElseThrow(() -> ApiException.notFound("Document"));
        if (!isAdmin && !d.getUserId().equals(callerId)) throw ApiException.notFound("Document");
        if (isAdmin) {
            profiles.findById(d.getUserId()).ifPresent(p -> scope.checkCity(p.getCityId()));
        }
        return d;
    }

    public byte[] fileBytes(VerificationDocument d) { return storage.read(d.getStoredName()); }

    @Transactional
    public DriverProfile setActiveVehicle(Long userId, Long vehicleId) {
        DriverProfile p = profileOrThrow(userId);
        Vehicle v = vehicles.findById(vehicleId).filter(x -> x.getOwnerUserId().equals(userId)).orElseThrow(() -> ApiException.notFound("Vehicle"));
        if (!v.isApproved()) throw ApiException.badRequest("VEHICLE_NOT_APPROVED", "This vehicle is not approved yet");
        if (p.isOnline()) throw ApiException.conflict("GO_OFFLINE_FIRST", "Please go offline before changing the vehicle");
        p.setActiveVehicleId(v.getId());
        p.setUpdatedAt(Instant.now());
        return profiles.save(p);
    }

    @Transactional
    public DriverProfile setSettlementCycle(Long userId, String cycle) {
        if (!Set.of("DAILY", "WEEKLY", "MONTHLY").contains(cycle)) throw ApiException.badRequest("INVALID_CYCLE", "Choose DAILY, WEEKLY or MONTHLY");
        DriverProfile p = profileOrThrow(userId);
        String old = p.getSettlementCycle();
        p.setSettlementCycle(cycle);
        p.setUpdatedAt(Instant.now());
        audit.record(userId, "SETTLEMENT_CYCLE_CHANGED", "DRIVER", userId, old, cycle, null);
        return profiles.save(p);
    }

    /** Go online for LocalRide. All checks run here so the app cannot skip them. */
    @Transactional
    public DriverProfile setOnline(Long userId, boolean online, Double lat, Double lng) {
        DriverProfile p = profiles.lock(userId).orElseThrow(() -> ApiException.badRequest("NOT_A_DRIVER", "Please start driver registration first"));
        if (online) {
            List<String> problems = onlineProblems(p);
            if (!problems.isEmpty()) throw ApiException.badRequest(problems.get(0), describe(problems.get(0)));
            if (lat == null || lng == null) throw ApiException.badRequest("LOCATION_REQUIRED", "Location is needed to go online");
            p.setCurrentLat(lat);
            p.setCurrentLng(lng);
            p.setLocationUpdatedAt(Instant.now());
        }
        p.setOnline(online);
        p.setUpdatedAt(Instant.now());
        return profiles.save(p);
    }

    /** Reasons the driver cannot be online now (empty list = OK). */
    public List<String> onlineProblems(DriverProfile p) {
        List<String> out = new ArrayList<>();
        if (!p.isApproved()) out.add("DRIVER_NOT_APPROVED");
        if (p.isLocalrideBlocked()) out.add("DRIVER_RESTRICTED");
        User u = users.findById(p.getUserId()).orElse(null);
        if (u == null || !User.ACTIVE.equals(u.getStatus())) out.add("ACCOUNT_NOT_ACTIVE");
        Vehicle v = p.getActiveVehicleId() == null ? null : vehicles.findById(p.getActiveVehicleId()).orElse(null);
        if (v == null || !v.isApproved()) out.add("VEHICLE_NOT_APPROVED");
        else if (!Vehicle.LOCAL_TYPES.contains(v.getVehicleType())) out.add("VEHICLE_NOT_FOR_LOCALRIDE");
        if (settings.getBool("driver.subscription.required_for_localride", true) && subscriptions.active(p.getUserId()).isEmpty()) {
            out.add("SUBSCRIPTION_REQUIRED");
        }
        return out;
    }

    private static String describe(String code) {
        return switch (code) {
            case "DRIVER_NOT_APPROVED" -> "Your driver account is not approved yet";
            case "DRIVER_RESTRICTED" -> "Your account is restricted. Please contact support.";
            case "ACCOUNT_NOT_ACTIVE" -> "Your account is not active";
            case "VEHICLE_NOT_APPROVED" -> "Please select an approved vehicle";
            case "VEHICLE_NOT_FOR_LOCALRIDE" -> "This vehicle type is not used for LocalRide";
            case "SUBSCRIPTION_REQUIRED" -> "Your subscription has ended. Please renew to go online.";
            default -> "You cannot go online now";
        };
    }

    @Transactional
    public void updateLocation(Long userId, double lat, double lng) {
        if (lat < -90 || lat > 90 || lng < -180 || lng > 180) throw ApiException.badRequest("INVALID_LOCATION", "Location is not valid");
        DriverProfile p = profileOrThrow(userId);
        p.setCurrentLat(lat);
        p.setCurrentLng(lng);
        p.setLocationUpdatedAt(Instant.now());
        profiles.save(p);
        locationListeners.orderedStream().forEach(l -> l.onLocation(userId, lat, lng));
    }

    public List<String> missingForDriver(Long userId) {
        List<String> missing = new ArrayList<>();
        LocalDate today = LocalDate.now(IST);
        for (String t : VerificationDocument.DRIVER_TYPES) {
            boolean ok = docs.findByOwnerTypeAndOwnerIdAndDocTypeAndStatusIn("DRIVER", userId, t, List.of("APPROVED")).stream().anyMatch(d -> d.isValidOn(today));
            if (!ok) missing.add(t);
        }
        return missing;
    }

    /** Documents a vehicle needs, by type (permit and fitness rules are Admin settings). */
    public Set<String> neededForVehicle(Vehicle v) {
        Set<String> needed = new LinkedHashSet<>(List.of("VEHICLE_RC", "INSURANCE"));
        if (csv("driver.vehicle.permit_required_types", "AUTO,CAB").contains(v.getVehicleType())) needed.add("PERMIT");
        if (csv("driver.vehicle.fitness_required_types", "CAB").contains(v.getVehicleType())) needed.add("FITNESS");
        return needed;
    }

    public List<String> missingForVehicle(Vehicle v) {
        Set<String> needed = neededForVehicle(v);
        LocalDate today = LocalDate.now(IST);
        List<String> missing = new ArrayList<>();
        for (String t : needed) {
            boolean ok = docs.findByOwnerTypeAndOwnerIdAndDocTypeAndStatusIn("VEHICLE", v.getId(), t, List.of("APPROVED")).stream().anyMatch(d -> d.isValidOn(today));
            if (!ok) missing.add(t);
        }
        return missing;
    }

    private Set<String> csv(String key, String def) {
        Set<String> s = new HashSet<>();
        for (String x : settings.getString(key, def).split(",")) if (!x.isBlank()) s.add(x.trim());
        return s;
    }

    // ------------------------------------------------------------------ admin side

    @Transactional
    public VerificationDocument reviewDocument(Long docId, String decision, String note, Long adminId) {
        VerificationDocument d = docs.findById(docId).orElseThrow(() -> ApiException.notFound("Document"));
        profiles.findById(d.getUserId()).ifPresent(p -> scope.checkCity(p.getCityId()));
        String newStatus = switch (decision) {
            case "APPROVE" -> "APPROVED";
            case "REJECT" -> "REJECTED";
            case "MORE_INFO" -> "MORE_INFO";
            default -> throw ApiException.badRequest("INVALID_DECISION", "Decision must be APPROVE, REJECT or MORE_INFO");
        };
        if (!"APPROVED".equals(newStatus) && (note == null || note.isBlank())) throw ApiException.badRequest("REASON_REQUIRED", "Please write what is wrong");
        if (!"SUBMITTED".equals(d.getStatus()) && !"MORE_INFO".equals(d.getStatus()) && !"APPROVED".equals(d.getStatus())) {
            throw ApiException.conflict("DOC_NOT_REVIEWABLE", "This document is " + d.getStatus());
        }
        String old = d.getStatus();
        d.setStatus(newStatus);
        d.setReviewNote(note);
        d.setReviewedBy(adminId);
        d.setReviewedAt(Instant.now());
        docs.save(d);
        audit.record(adminId, "DOCUMENT_" + newStatus, "DOCUMENT", docId, old, newStatus, note);
        if (!"APPROVED".equals(newStatus)) {
            notifications.notify(d.getUserId(), "DOCUMENT_UPDATE", AuthService.params("message",
                    "Your " + d.getDocType().replace('_', ' ').toLowerCase() + " needs attention: " + note), "Documents", "{message}");
        }
        return d;
    }

    /** Approve / reject / ask for more information about the driver (not the vehicle). */
    @Transactional
    public DriverProfile reviewDriver(Long driverId, String decision, String note, Long adminId) {
        DriverProfile p = profiles.lock(driverId).orElseThrow(() -> ApiException.notFound("Driver"));
        scope.checkCity(p.getCityId());
        if (DriverProfile.SUSPENDED.equals(p.getStatus())) throw ApiException.conflict("DRIVER_SUSPENDED", "Reinstate the driver instead");
        String old = p.getStatus();
        User u = users.findById(driverId).orElseThrow();
        switch (decision) {
            case "APPROVE" -> {
                List<String> missing = missingForDriver(driverId);
                if (!missing.isEmpty()) throw ApiException.badRequest("DOCUMENTS_NOT_APPROVED", "Approve these documents first: " + missing);
                p.setStatus(DriverProfile.APPROVED);
                p.setApprovedAt(Instant.now());
                u.getRoles().add(Role.DRIVER);
                users.save(u);
            }
            case "REJECT", "MORE_INFO" -> {
                if (note == null || note.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason");
                p.setStatus("REJECT".equals(decision) ? DriverProfile.REJECTED : DriverProfile.MORE_INFO);
                p.setOnline(false);
                u.getRoles().remove(Role.DRIVER);
                users.save(u);
            }
            default -> throw ApiException.badRequest("INVALID_DECISION", "Decision must be APPROVE, REJECT or MORE_INFO");
        }
        p.setReviewNote(note);
        p.setUpdatedAt(Instant.now());
        profiles.save(p);
        audit.record(adminId, "DRIVER_" + p.getStatus(), "DRIVER", driverId, old, p.getStatus(), note);
        notifications.notify(driverId, "DOCUMENT_UPDATE", AuthService.params("message", switch (p.getStatus()) {
            case "APPROVED" -> "Your driver account is approved. Welcome to RideBooking!";
            case "REJECTED" -> "Your driver application was not approved: " + note;
            default -> "More information is needed for your driver application: " + note;
        }), "Driver account", "{message}");
        if (p.isApproved()) {
            String approved = approvedLocalType(driverId); // the free months depend on the approved vehicle's type
            subscriptions.startFreePeriod(driverId, approved != null ? approved : vehiclesTypeFor(driverId), true, approved != null);
        }
        return p;
    }

    private String approvedLocalType(Long driverId) {
        return vehicles.findByOwnerUserIdOrderByCreatedAtDesc(driverId).stream()
                .filter(v -> v.isApproved() && Vehicle.LOCAL_TYPES.contains(v.getVehicleType())).map(Vehicle::getVehicleType).findFirst().orElse(null);
    }

    private String vehiclesTypeFor(Long driverId) {
        return vehicles.findByOwnerUserIdOrderByCreatedAtDesc(driverId).stream()
                .filter(v -> Vehicle.LOCAL_TYPES.contains(v.getVehicleType())).map(Vehicle::getVehicleType).findFirst().orElse(null);
    }

    @Transactional
    public Vehicle reviewVehicle(Long vehicleId, String decision, String note, Long adminId) {
        Vehicle v = vehicles.findById(vehicleId).orElseThrow(() -> ApiException.notFound("Vehicle"));
        profiles.findById(v.getOwnerUserId()).ifPresent(p -> scope.checkCity(p.getCityId()));
        String old = v.getStatus();
        switch (decision) {
            case "APPROVE" -> {
                List<String> missing = missingForVehicle(v);
                if (!missing.isEmpty()) throw ApiException.badRequest("DOCUMENTS_NOT_APPROVED", "Approve these vehicle documents first: " + missing);
                v.setStatus("APPROVED");
            }
            case "REJECT" -> v.setStatus("REJECTED");
            case "MORE_INFO" -> v.setStatus("MORE_INFO");
            case "SUSPEND" -> v.setStatus("SUSPENDED");
            default -> throw ApiException.badRequest("INVALID_DECISION", "Decision must be APPROVE, REJECT, MORE_INFO or SUSPEND");
        }
        if (!"APPROVED".equals(v.getStatus()) && (note == null || note.isBlank())) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason");
        v.setReviewNote(note);
        v.setReviewedBy(adminId);
        v.setReviewedAt(Instant.now());
        vehicles.save(v);
        if (!v.isApproved()) {
            profiles.findById(v.getOwnerUserId()).filter(p -> v.getId().equals(p.getActiveVehicleId())).ifPresent(p -> {
                p.setOnline(false);
                p.setActiveVehicleId(null);
                profiles.save(p);
            });
        } else {
            profiles.findById(v.getOwnerUserId()).filter(p -> p.getActiveVehicleId() == null).ifPresent(p -> {
                p.setActiveVehicleId(v.getId());
                profiles.save(p);
            });
            if (Vehicle.LOCAL_TYPES.contains(v.getVehicleType())) {
                subscriptions.startFreePeriod(v.getOwnerUserId(), v.getVehicleType(),
                        profiles.findById(v.getOwnerUserId()).map(DriverProfile::isApproved).orElse(false), true);
            }
        }
        audit.record(adminId, "VEHICLE_" + v.getStatus(), "VEHICLE", vehicleId, old, v.getStatus(), note);
        notifications.notify(v.getOwnerUserId(), "DOCUMENT_UPDATE", AuthService.params("message",
                "Vehicle " + v.getRegistrationNumber() + " is now " + v.getStatus().toLowerCase().replace('_', ' ') + (note == null ? "" : ": " + note)),
                "Vehicle", "{message}");
        return v;
    }

    @Transactional
    public DriverProfile suspend(Long driverId, String reason, Long adminId) {
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason");
        DriverProfile p = profiles.lock(driverId).orElseThrow(() -> ApiException.notFound("Driver"));
        scope.checkCity(p.getCityId());
        String old = p.getStatus();
        p.setStatus(DriverProfile.SUSPENDED);
        p.setOnline(false);
        p.setReviewNote(reason);
        p.setUpdatedAt(Instant.now());
        audit.record(adminId, "DRIVER_SUSPENDED", "DRIVER", driverId, old, DriverProfile.SUSPENDED, reason);
        notifications.notify(driverId, "DOCUMENT_UPDATE", AuthService.params("message", "Your driver account is suspended: " + reason), "Driver account", "{message}");
        return profiles.save(p);
    }

    @Transactional
    public DriverProfile reinstate(Long driverId, String reason, Long adminId) {
        DriverProfile p = profiles.lock(driverId).orElseThrow(() -> ApiException.notFound("Driver"));
        scope.checkCity(p.getCityId());
        if (!DriverProfile.SUSPENDED.equals(p.getStatus())) throw ApiException.conflict("NOT_SUSPENDED", "Driver is not suspended");
        if (!missingForDriver(driverId).isEmpty()) throw ApiException.badRequest("DOCUMENTS_NOT_APPROVED", "Driver documents are not valid");
        p.setStatus(DriverProfile.APPROVED);
        p.setReviewNote(reason);
        p.setUpdatedAt(Instant.now());
        audit.record(adminId, "DRIVER_REINSTATED", "DRIVER", driverId, DriverProfile.SUSPENDED, DriverProfile.APPROVED, reason);
        return profiles.save(p);
    }

    /** Restrictions: block one service without suspending the whole account. */
    @Transactional
    public DriverProfile restrict(Long driverId, boolean localride, boolean friendlyride, String reason, Long adminId) {
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason");
        DriverProfile p = profiles.lock(driverId).orElseThrow(() -> ApiException.notFound("Driver"));
        scope.checkCity(p.getCityId());
        String old = "local=" + p.isLocalrideBlocked() + " friendly=" + p.isFriendlyrideBlocked();
        p.setLocalrideBlocked(localride);
        p.setFriendlyrideBlocked(friendlyride);
        p.setRestrictionReason(localride || friendlyride ? reason : null);
        if (localride) p.setOnline(false);
        p.setUpdatedAt(Instant.now());
        audit.record(adminId, "DRIVER_RESTRICTIONS", "DRIVER", driverId, old, "local=" + localride + " friendly=" + friendlyride, reason);
        return profiles.save(p);
    }

    public org.springframework.data.domain.Page<DriverProfile> adminSearch(String status, int page) {
        List<Long> filter = scope.cityFilter();
        var pr = org.springframework.data.domain.PageRequest.of(page, 50);
        String st = status == null || status.isBlank() ? null : status;
        return filter == null ? profiles.searchAll(st, pr) : profiles.searchInCities(st, filter, pr);
    }

    public ProfileView adminView(Long driverId) {
        DriverProfile p = profiles.findById(driverId).orElseThrow(() -> ApiException.notFound("Driver"));
        scope.checkCity(p.getCityId());
        return view(driverId);
    }

    // ------------------------------------------------------------------ document expiry

    /** Runs every 6 hours: warn before expiry; mark expired; restrict when a required document expired. */
    @Scheduled(fixedDelay = 6 * 3600_000L, initialDelay = 120_000L)
    @Transactional
    public void checkDocumentExpiry() {
        runExpiryCheck(LocalDate.now(IST));
    }

    @Transactional
    public int runExpiryCheck(LocalDate today) {
        int changed = 0;
        int days = settings.getInt("driver.doc_expiry_alert_days", 30);
        for (VerificationDocument d : docs.findByStatusAndExpiresOnLessThanEqualAndExpiryAlertSentAtIsNull("APPROVED", today.plusDays(days))) {
            if (d.getExpiresOn().isBefore(today)) continue;
            d.setExpiryAlertSentAt(Instant.now());
            docs.save(d);
            notifications.notify(d.getUserId(), "DOCUMENT_UPDATE", AuthService.params("message",
                    "Your " + d.getDocType().replace('_', ' ').toLowerCase() + " expires on " + d.getExpiresOn() + ". Please upload the renewed document."),
                    "Documents", "{message}");
            changed++;
        }
        boolean restrict = settings.getBool("driver.auto_restrict_on_expiry", true);
        for (VerificationDocument d : docs.findByStatusAndExpiresOnBefore("APPROVED", today)) {
            d.setStatus("EXPIRED");
            docs.save(d);
            changed++;
            notifications.notify(d.getUserId(), "DOCUMENT_UPDATE", AuthService.params("message",
                    "Your " + d.getDocType().replace('_', ' ').toLowerCase() + " has expired. New rides are paused until you upload a valid one."),
                    "Documents", "{message}");
            if (restrict) {
                profiles.findById(d.getUserId()).ifPresent(p -> {
                    p.setLocalrideBlocked(true);
                    p.setFriendlyrideBlocked(true);
                    p.setOnline(false);
                    p.setRestrictionReason("Document expired: " + d.getDocType());
                    profiles.save(p);
                    audit.record(null, "DRIVER_AUTO_RESTRICTED", "DRIVER", p.getUserId(), null, d.getDocType(), "Document expired");
                });
            }
        }
        if (changed > 0) log.info("Document expiry check: {} changes", changed);
        return changed;
    }
}
