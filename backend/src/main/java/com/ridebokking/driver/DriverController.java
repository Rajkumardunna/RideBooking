package com.ridebokking.driver;

import com.ridebokking.payment.Payment;
import com.ridebokking.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Driver mode of the app: onboarding, documents, vehicles, online/offline, subscription and earnings. */
@RestController
@RequestMapping("/api/driver")
public class DriverController {

    private final DriverService drivers;
    private final SubscriptionService subscriptions;
    private final EarningsService earnings;
    private final DriverRepositories.VehicleRepository vehicles;
    private final com.ridebokking.localride.RideRingtones ringtones;

    public DriverController(DriverService drivers, SubscriptionService subscriptions, EarningsService earnings,
                            DriverRepositories.VehicleRepository vehicles, com.ridebokking.localride.RideRingtones ringtones) {
        this.drivers = drivers;
        this.subscriptions = subscriptions;
        this.earnings = earnings;
        this.vehicles = vehicles;
        this.ringtones = ringtones;
    }

    public record StartRequest(@NotNull Long cityId) {}
    public record VehicleRequest(@NotBlank String vehicleType, @NotBlank String registrationNumber, String make, String model,
                                 String color, @Min(1) @Max(8) int seats) {}
    public record ActiveVehicle(@NotNull Long vehicleId) {}
    public record CycleRequest(@NotBlank String cycle) {}
    public record OnlineRequest(boolean online, Double lat, Double lng) {}
    public record LocationRequest(@NotNull @DecimalMin("-90") @DecimalMax("90") Double lat, @NotNull @DecimalMin("-180") @DecimalMax("180") Double lng) {}
    public record PayRequest(@NotNull Long planId, @NotBlank String method) {}

    @PostMapping("/start")
    public DriverProfile start(@Valid @RequestBody StartRequest r) { return drivers.start(CurrentUser.id(), r.cityId()); }

    @GetMapping("/profile")
    public DriverService.ProfileView profile() { return drivers.view(CurrentUser.id()); }

    @GetMapping("/vehicles")
    public List<Vehicle> myVehicles() { return vehicles.findByOwnerUserIdOrderByCreatedAtDesc(CurrentUser.id()); }

    @PostMapping("/vehicles")
    public Vehicle addVehicle(@Valid @RequestBody VehicleRequest r) {
        return drivers.addVehicle(CurrentUser.id(), r.vehicleType(), r.registrationNumber(), r.make(), r.model(), r.color(), r.seats());
    }

    @PutMapping("/active-vehicle")
    public DriverProfile activeVehicle(@Valid @RequestBody ActiveVehicle r) { return drivers.setActiveVehicle(CurrentUser.id(), r.vehicleId()); }

    @PostMapping(value = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public VerificationDocument upload(@RequestParam String ownerType, @RequestParam(required = false) Long vehicleId,
                                       @RequestParam String docType, @RequestParam(required = false) String docNumber,
                                       @RequestParam(required = false) LocalDate expiresOn, @RequestParam("file") MultipartFile file) {
        return drivers.upload(CurrentUser.id(), ownerType, vehicleId, docType, docNumber, expiresOn, file);
    }

    @GetMapping("/documents/{id}/file")
    public ResponseEntity<Resource> file(@PathVariable Long id) {
        VerificationDocument d = drivers.documentForDownload(id, CurrentUser.id(), false);
        return fileResponse(drivers, d);
    }

    static ResponseEntity<Resource> fileResponse(DriverService drivers, VerificationDocument d) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(d.getContentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"document-" + d.getId() + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(new org.springframework.core.io.ByteArrayResource(drivers.fileBytes(d)));
    }

    @PostMapping("/submit")
    public DriverProfile submit() { return drivers.submit(CurrentUser.id()); }

    @PutMapping("/settlement-cycle")
    public DriverProfile cycle(@Valid @RequestBody CycleRequest r) { return drivers.setSettlementCycle(CurrentUser.id(), r.cycle()); }

    @PostMapping("/online")
    public DriverProfile online(@RequestBody OnlineRequest r) { return drivers.setOnline(CurrentUser.id(), r.online(), r.lat(), r.lng()); }

    @GetMapping("/online/check")
    public Map<String, Object> onlineCheck() {
        List<String> problems = drivers.onlineProblems(drivers.profileOrThrow(CurrentUser.id()));
        return Map.of("canGoOnline", problems.isEmpty(), "problems", problems,
                "ring", ringtones.current());
    }

    @PostMapping("/location")
    public Map<String, Boolean> location(@Valid @RequestBody LocationRequest r) {
        drivers.updateLocation(CurrentUser.id(), r.lat(), r.lng());
        return Map.of("ok", true);
    }

    @GetMapping("/subscription")
    public Map<String, Object> subscription() {
        Long id = CurrentUser.id();
        DriverProfile p = drivers.profileOrThrow(id);
        String type = p.getActiveVehicleId() == null ? null : vehicles.findById(p.getActiveVehicleId()).map(Vehicle::getVehicleType).orElse(null);
        return Map.of("active", subscriptions.active(id).map(Object.class::cast).orElse(Map.of()),
                "history", subscriptions.history(id), "plans", subscriptions.plansFor(type));
    }

    @PostMapping("/subscription/pay")
    public Payment pay(@Valid @RequestBody PayRequest r, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return subscriptions.startPayment(CurrentUser.id(), r.planId(), r.method(), key);
    }

    @GetMapping("/earnings")
    public EarningsService.Earnings earnings(@RequestParam(defaultValue = "DAILY") String period) {
        drivers.profileOrThrow(CurrentUser.id());
        return earnings.earnings(CurrentUser.id(), period);
    }

    @GetMapping("/bonuses")
    public List<EarningsService.BonusProgress> bonuses() { return earnings.driverBonuses(CurrentUser.id()); }
}
