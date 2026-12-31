package com.ridebokking.driver;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.ride.RideITBase;
import com.ridebokking.testdata.TestAccounts;
import com.ridebokking.user.Role;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

class DriverIT extends RideITBase {

    private static final byte[] PDF = "%PDF-1.4\n% IT test document\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);

    @Autowired SubscriptionService subscriptions;
    @Autowired EarningsService earnings;
    @Autowired DriverRepositories.SettlementRepository settlements;
    @Autowired DriverRepositories.VerificationDocumentRepository docs;

    private ResultActions upload(String token, String ownerType, Long vehicleId, String docType, LocalDate expires, byte[] data) throws Exception {
        var b = multipart("/api/driver/documents").file(new MockMultipartFile("file", "doc.pdf", "application/pdf", data))
                .param("ownerType", ownerType).param("docType", docType).param("docNumber", "N-" + docType);
        if (vehicleId != null) b.param("vehicleId", vehicleId.toString());
        if (expires != null) b.param("expiresOn", expires.toString());
        b.header("Authorization", "Bearer " + token);
        return mvc.perform(b);
    }

    @Test
    void onboardingDocumentApprovalGrantsDriverRoleButVehicleIsSeparate() throws Exception {
        var person = newUser("IT New Driver");
        String tok = login(person.phone());
        String admin = login(TestAccounts.SUPER_ADMIN);
        LocalDate in2y = LocalDate.now().plusYears(2);

        postJson("/api/driver/start", tok, Map.of("cityId", city("HYD").getId())).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"));
        long vehicleId = readLong(postJson("/api/driver/vehicles", tok, Map.of("vehicleType", "AUTO", "registrationNumber", "ts 09 ua 4321", "seats", 3))
                .andExpect(status().isOk()).andExpect(jsonPath("$.registrationNumber").value("TS09UA4321")), "$.id");
        // submit without documents is refused
        postJson("/api/driver/submit", tok, null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DOCUMENTS_MISSING"));
        // only real JPG/PNG/PDF files are accepted (checked by content, not by name)
        upload(tok, "DRIVER", null, "IDENTITY", null, "hello, not a pdf".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FILE_TYPE_NOT_ALLOWED"));
        // a licence needs an expiry date
        upload(tok, "DRIVER", null, "DRIVING_LICENCE", null, PDF).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("EXPIRY_REQUIRED"));

        long idDoc = readLong(upload(tok, "DRIVER", null, "IDENTITY", null, PDF).andExpect(status().isOk()), "$.id");
        long dlDoc = readLong(upload(tok, "DRIVER", null, "DRIVING_LICENCE", in2y, PDF).andExpect(status().isOk()), "$.id");
        // the vehicle's papers are needed too
        postJson("/api/driver/submit", tok, null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DOCUMENTS_MISSING"))
                .andExpect(jsonPath("$.message").value("Please upload the RC of TS09UA4321"));
        List<Long> vDocs = List.of(
                readLong(upload(tok, "VEHICLE", vehicleId, "VEHICLE_RC", in2y, PDF).andExpect(status().isOk()), "$.id"),
                readLong(upload(tok, "VEHICLE", vehicleId, "INSURANCE", in2y, PDF).andExpect(status().isOk()), "$.id"),
                readLong(upload(tok, "VEHICLE", vehicleId, "PERMIT", in2y, PDF).andExpect(status().isOk()), "$.id"));
        String stored = docs.findById(idDoc).orElseThrow().getStoredName();
        // owner can download; the stored name is never sent to the app
        get("/api/driver/documents/" + idDoc + "/file", tok).andExpect(status().isOk());
        get("/api/driver/documents/" + idDoc + "/file", login(TestAccounts.CUSTOMER_MALE)).andExpect(status().isNotFound());
        String profileJson = get("/api/driver/profile", tok).andReturn().getResponse().getContentAsString();
        assertFalse(profileJson.contains(stored));

        postJson("/api/driver/submit", tok, null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        // Regression (phone test): uploaded documents waiting for review are "pending", not "still needed".
        get("/api/driver/profile", tok).andExpect(status().isOk())
                .andExpect(jsonPath("$.requirements[?(@.docType=='IDENTITY')].state").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.requirements[?(@.docType=='DRIVING_LICENCE')].state").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.requirements[?(@.docType=='PERMIT')].state").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.requirements[?(@.docType=='FITNESS')]").isEmpty());

        // the driver cannot be approved before the documents are approved
        postJson("/api/admin/drivers/" + person.id() + "/review", admin, Map.of("decision", "APPROVE"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DOCUMENTS_NOT_APPROVED"));
        // reject one document with a reason, driver re-uploads (resubmission), admin approves
        postJson("/api/admin/drivers/documents/" + dlDoc + "/review", admin, Map.of("decision", "REJECT", "note", "Photo is blurred"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
        get("/api/driver/profile", tok)
                .andExpect(jsonPath("$.requirements[?(@.docType=='DRIVING_LICENCE')].state").value("REJECTED"))
                .andExpect(jsonPath("$.requirements[?(@.docType=='DRIVING_LICENCE')].note").value("Photo is blurred"));
        long dl2 = readLong(upload(tok, "DRIVER", null, "DRIVING_LICENCE", in2y, PDF).andExpect(status().isOk()), "$.id");
        assertEquals("REPLACED", docs.findById(dlDoc).orElseThrow().getStatus());
        for (long d : List.of(idDoc, dl2)) {
            postJson("/api/admin/drivers/documents/" + d + "/review", admin, Map.of("decision", "APPROVE")).andExpect(status().isOk());
        }
        assertFalse(users.findById(person.id()).orElseThrow().getRoles().contains(Role.DRIVER));
        get("/api/admin/drivers/" + person.id(), admin)
                .andExpect(jsonPath("$.requirements[?(@.docType=='IDENTITY')].state").value("APPROVED"))
                .andExpect(jsonPath("$.requirements[?(@.docType=='VEHICLE_RC')].state").value("PENDING_REVIEW"));
        postJson("/api/admin/drivers/" + person.id() + "/review", admin, Map.of("decision", "APPROVE"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
        assertTrue(users.findById(person.id()).orElseThrow().getRoles().contains(Role.DRIVER), "approval grants the DRIVER role");

        // the vehicle is still separate and not approved: cannot go online
        assertEquals("PENDING", vehicles.findById(vehicleId).orElseThrow().getStatus());
        postJson("/api/driver/online", tok, Map.of("online", true, "lat", 17.45, "lng", 78.40))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VEHICLE_NOT_APPROVED"));
        // vehicle approval needs its own documents approved
        postJson("/api/admin/vehicles/" + vehicleId + "/review", admin, Map.of("decision", "APPROVE"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DOCUMENTS_NOT_APPROVED"));
        for (long d : vDocs) postJson("/api/admin/drivers/documents/" + d + "/review", admin, Map.of("decision", "APPROVE")).andExpect(status().isOk());
        postJson("/api/admin/vehicles/" + vehicleId + "/review", admin, Map.of("decision", "APPROVE")).andExpect(status().isOk());
        assertEquals(vehicleId, profiles.findById(person.id()).orElseThrow().getActiveVehicleId());
        // trial subscription started automatically (seeded AUTO plan has 15 trial days)
        assertTrue(subscriptions.active(person.id()).isPresent());
        postJson("/api/driver/online", tok, Map.of("online", true, "lat", 17.45, "lng", 78.40)).andExpect(status().isOk())
                .andExpect(jsonPath("$.online").value(true));
        postJson("/api/driver/online", tok, Map.of("online", false)).andExpect(status().isOk());
    }

    @Test
    void submitNeedsAVehicleUnlessSuperAdminSwitchesThatOff() throws Exception {
        String tok = login(newUser("IT No Vehicle").phone());
        postJson("/api/driver/start", tok, Map.of("cityId", city("HYD").getId())).andExpect(status().isOk());
        upload(tok, "DRIVER", null, "IDENTITY", null, PDF).andExpect(status().isOk());
        upload(tok, "DRIVER", null, "DRIVING_LICENCE", LocalDate.now().plusYears(2), PDF).andExpect(status().isOk());
        postJson("/api/driver/submit", tok, null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VEHICLE_MISSING"));
        String admin = login(TestAccounts.SUPER_ADMIN);
        putJson("/api/admin/settings/driver.signup.vehicle_required", admin, Map.of("value", "false", "reason", "test")).andExpect(status().isOk());
        try {
            postJson("/api/driver/submit", tok, null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        } finally {
            putJson("/api/admin/settings/driver.signup.vehicle_required", admin, Map.of("value", "true", "reason", "test")).andExpect(status().isOk());
        }
    }

    @Test
    void subscriptionExpiryBlocksGoingOnlineUntilRenewed() throws Exception {
        var d = eligible("CAB", 17.45, 78.40);
        String tok = login(d.phone());
        DriverSubscription s = subs.findByDriverUserIdOrderByCreatedAtDesc(d.id()).get(0);
        s.setEndAt(Instant.now().minusSeconds(5));
        subs.save(s);
        subscriptions.runExpiry(Instant.now());
        assertEquals("EXPIRED", subs.findById(s.getId()).orElseThrow().getStatus());
        assertFalse(profiles.findById(d.id()).orElseThrow().isOnline(), "an expired driver is taken offline");
        postJson("/api/driver/online", tok, Map.of("online", true, "lat", 17.45, "lng", 78.40))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SUBSCRIPTION_REQUIRED"));
        // paying a subscription with cash is refused
        Long plan = subscriptions.plansFor("CAB").get(0).getId();
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/driver/subscription/pay").header("Idempotency-Key", "it-sub-" + d.id()),
                tok, Map.of("planId", plan, "method", "CASH")).andExpect(status().isBadRequest());
        // Admin grants free access
        postJson("/api/admin/subscriptions/grant", login(TestAccounts.SUPER_ADMIN),
                Map.of("driverUserId", d.id(), "kind", "FREE_ACCESS", "days", 7, "reason", "IT renewal")).andExpect(status().isOk());
        postJson("/api/driver/online", tok, Map.of("online", true, "lat", 17.45, "lng", 78.40)).andExpect(status().isOk());
    }

    @Test
    void settlementGenerationAndStatusUpdate() throws Exception {
        var d = eligible("AUTO", 17.45, 78.40);
        var d2 = eligible("AUTO", 17.45, 78.40);
        for (var x : List.of(d, d2)) {
            DriverProfile p = profiles.findById(x.id()).orElseThrow();
            p.setSettlementCycle("DAILY");
            profiles.save(p);
        }
        earnings.add(d.id(), "RIDE_EARNING", new BigDecimal("500"), "ONLINE", "LOCAL", null, "IT1", "online ride", true, null);
        earnings.add(d.id(), "RIDE_EARNING", new BigDecimal("200"), "CASH", "LOCAL", null, "IT2", "cash ride", true, null);
        earnings.add(d.id(), "CASH_COLLECTED", new BigDecimal("-200"), "CASH", "LOCAL", null, "IT2", "cash with driver", true, null);
        earnings.add(d2.id(), "DRIVER_CANCEL_PENALTY", new BigDecimal("-20"), "NA", "LOCAL", null, "IT3", "penalty only", true, null);

        List<Settlement> made = earnings.generate("DAILY", Instant.now().plusSeconds(2));
        Settlement s = made.stream().filter(x -> x.getDriverUserId().equals(d.id())).findFirst().orElseThrow();
        assertEquals(0, s.getAmount().compareTo(new BigDecimal("500")));
        assertEquals(3, s.getEntryCount());
        assertTrue(made.stream().noneMatch(x -> x.getDriverUserId().equals(d2.id())), "nothing to pay when the balance is not positive");
        // running again does not pay the same entries twice
        assertTrue(earnings.generate("DAILY", Instant.now().plusSeconds(2)).stream().noneMatch(x -> x.getDriverUserId().equals(d.id())));

        String admin = login(TestAccounts.SUPER_ADMIN);
        postJson("/api/admin/settlements/" + s.getId() + "/status", admin, Map.of("status", "FAILED", "referenceOrReason", "Bank rejected"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("FAILED"));
        // failed settlement entries are released and paid in the next run
        Settlement again = earnings.generate("DAILY", Instant.now().plusSeconds(2)).stream()
                .filter(x -> x.getDriverUserId().equals(d.id())).findFirst().orElseThrow();
        assertEquals(0, again.getAmount().compareTo(new BigDecimal("500")));
        postJson("/api/admin/settlements/" + again.getId() + "/status", admin, Map.of("status", "COMPLETED", "referenceOrReason", "UTR123"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
        // the run API works and is admin-only
        postJson("/api/admin/settlements/run", admin, Map.of("cycle", "DAILY")).andExpect(status().isOk());
        postJson("/api/admin/settlements/run", login(d.phone()), Map.of("cycle", "DAILY")).andExpect(status().isForbidden());
    }

    @Test
    void cityAdminSeesOnlyDriversOfTheirCities() throws Exception {
        var hydDriver = newDriver("BIKE", "HYD", 17.45, 78.40, false, false, true);
        var vjaDriver = newDriver("BIKE", "VJA", 16.50, 80.64, false, false, true);
        String cityAdmin = login(TestAccounts.CITY_ADMIN_HYD);
        get("/api/admin/drivers/" + hydDriver.id(), cityAdmin).andExpect(status().isOk());
        get("/api/admin/drivers/" + vjaDriver.id(), cityAdmin).andExpect(status().isForbidden());
        postJson("/api/admin/drivers/" + vjaDriver.id() + "/suspend", cityAdmin, Map.of("reason", "x")).andExpect(status().isForbidden());
        List<Integer> listed = read(get("/api/admin/drivers?size=500", cityAdmin).andExpect(status().isOk()), "$.content[*].userId");
        assertTrue(listed.stream().noneMatch(i -> i.longValue() == vjaDriver.id()));
        Long vjaCity = city("VJA").getId();
        List<Integer> cityIds = read(get("/api/admin/drivers", cityAdmin), "$.content[*].cityId");
        assertTrue(cityIds.stream().noneMatch(i -> i.longValue() == vjaCity));
        get("/api/admin/drivers/" + vjaDriver.id(), login(TestAccounts.SUPER_ADMIN)).andExpect(status().isOk());
        // customers cannot use driver admin APIs
        get("/api/admin/drivers", login(TestAccounts.CUSTOMER_MALE)).andExpect(status().isForbidden());
    }
}
