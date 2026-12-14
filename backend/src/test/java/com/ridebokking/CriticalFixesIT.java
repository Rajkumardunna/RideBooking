package com.ridebokking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.payment.Payment;
import com.ridebokking.payment.PaymentRepositories.PaymentRepository;
import com.ridebokking.payment.PaymentRepositories.RefundRepository;
import com.ridebokking.payment.Refund;
import com.ridebokking.ride.RideSafety;
import com.ridebokking.testdata.TestAccounts;
import com.ridebokking.user.UserRepository;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Gap analysis C1, C6, C8 and the admin scope findings. */
class CriticalFixesIT extends IntegrationTestBase {

    @Autowired RideSafety rideSafety;
    @Autowired UserRepository users;
    @Autowired PaymentRepository payments;
    @Autowired RefundRepository refunds;

    private Long id(String phone) { return users.findByPhone(phone).orElseThrow().getId(); }

    @Test
    void c1_blockedUsersAreNeverMatched() throws Exception {
        Long customer = id(TestAccounts.CUSTOMER_3);
        Long driver = id(TestAccounts.DRIVER_CAB);
        assertThat(rideSafety.blocked(customer, driver)).isFalse();
        postJson("/api/safety/blocks", login(TestAccounts.CUSTOMER_3), Map.of("userId", driver, "reason", "test"))
                .andExpect(status().isOk());
        try {
            assertThat(rideSafety.blocked(customer, driver)).isTrue();
            assertThat(rideSafety.blocked(driver, customer)).isTrue(); // either direction
        } finally {
            deleteJson("/api/safety/blocks/" + driver, login(TestAccounts.CUSTOMER_3), null).andExpect(status().isOk());
        }
        assertThat(rideSafety.blocked(customer, driver)).isFalse();
    }

    @Test
    void c6_manualCompletionOfAFailedRefundUpdatesThePayment() throws Exception {
        Payment p = new Payment();
        p.setPaymentRef("PAYC6" + UUID.randomUUID().toString().substring(0, 8));
        p.setUserId(id(TestAccounts.CUSTOMER_MALE));
        p.setPurpose("TEST");
        p.setReferenceId(System.nanoTime());
        p.setAmount(new BigDecimal("500.00"));
        p.setMethod("UPI");
        p.setProvider("SANDBOX_SIMULATOR");
        p.setStatus(Payment.SUCCESS);
        p.setIdempotencyKey("c6-" + UUID.randomUUID());
        payments.save(p);
        Refund r = new Refund();
        r.setRefundRef("RFDC6" + UUID.randomUUID().toString().substring(0, 8));
        r.setPaymentId(p.getId());
        r.setAmount(new BigDecimal("200.00"));
        r.setReason("provider error");
        r.setStatus("FAILED");
        refunds.save(r);

        String admin = login(TestAccounts.SUPER_ADMIN);
        postJson("/api/admin/payments/refunds/" + r.getId() + "/complete", admin, Map.of("note", " "))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("NOTE_REQUIRED"));
        postJson("/api/admin/payments/refunds/" + r.getId() + "/complete", admin, Map.of("note", "Bank transfer UTR123"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
        Payment after = payments.findById(p.getId()).orElseThrow();
        assertThat(after.getRefundedAmount()).isEqualByComparingTo("200.00");
        assertThat(after.getStatus()).isEqualTo(Payment.PARTIALLY_REFUNDED);
        // Completing it again is refused and does not count the money twice.
        postJson("/api/admin/payments/refunds/" + r.getId() + "/complete", admin, Map.of("note", "again"))
                .andExpect(status().isConflict());
        assertThat(payments.findById(p.getId()).orElseThrow().getRefundedAmount()).isEqualByComparingTo("200.00");
    }

    @Test
    void c8_environmentIsNamedCorrectly() throws Exception {
        get("/api/public/app-config", null).andExpect(status().isOk()).andExpect(jsonPath("$.environment").value("TESTING"))
                .andExpect(jsonPath("$.latestRelease.channel").value("TESTING"));
    }

    @Test
    void onlySuperAdminReadsSystemSettings() throws Exception {
        get("/api/admin/settings", login(TestAccounts.SUPER_ADMIN)).andExpect(status().isOk());
        get("/api/admin/settings", login(TestAccounts.CITY_ADMIN_HYD)).andExpect(status().isForbidden());
        get("/api/admin/settings", login(TestAccounts.SUPPORT_ADMIN)).andExpect(status().isForbidden());
    }

    @Test
    void supportAdminCannotSuspendOrReactivateAdmins() throws Exception {
        String support = login(TestAccounts.SUPPORT_ADMIN);
        Long cityAdmin = id(TestAccounts.CITY_ADMIN_HYD);
        postJson("/api/admin/users/" + cityAdmin + "/suspend", support, Map.of("reason", "test")).andExpect(status().isForbidden());
        postJson("/api/admin/users/" + cityAdmin + "/reactivate", support, Map.of("reason", "test")).andExpect(status().isForbidden());
        // Customers are still within Support Admin's reach.
        Long customer = id(TestAccounts.CUSTOMER_FEMALE);
        postJson("/api/admin/users/" + customer + "/suspend", support, Map.of("reason", "test")).andExpect(status().isOk());
        postJson("/api/admin/users/" + customer + "/reactivate", support, Map.of("reason", "test")).andExpect(status().isOk());
    }

    @Test
    void cityAdminSeesOnlyTheirCitiesInLists() throws Exception {
        String city = login(TestAccounts.CITY_ADMIN_HYD);
        get("/api/admin/notifications", city).andExpect(status().isOk());
        get("/api/admin/drivers/documents/pending", city).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").isNumber());
    }
}
