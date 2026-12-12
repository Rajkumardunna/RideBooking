package com.ridebokking.support;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.testdata.TestAccounts;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SupportTicketIT extends IntegrationTestBase {

    @Test
    void ticketLifecycleWithPermissions() throws Exception {
        String customer = login(TestAccounts.CUSTOMER_MALE);
        String other = login(TestAccounts.CUSTOMER_FEMALE);
        String support = login(TestAccounts.SUPPORT_ADMIN);

        var created = postJson("/api/support/tickets", customer, Map.of("category", "REFUND", "subject", "Refund not received",
                "description", "I cancelled booking BTB123 but no refund yet", "relatedType", "BUS_BOOKING", "relatedId", 123,
                "priority", "URGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.priority").value("NORMAL")) // customers cannot self-mark URGENT
                .andExpect(jsonPath("$.requesterRole").value("CUSTOMER"));
        long id = readLong(created, "$.id");

        // Only the owner can see it
        get("/api/support/tickets/" + id, other).andExpect(status().isNotFound());
        get("/api/support/tickets", customer).andExpect(jsonPath("$.content[0].id").value(id));
        // Customers cannot use staff APIs; City Admin cannot read tickets
        get("/api/admin/support/tickets", customer).andExpect(status().isForbidden());
        get("/api/admin/support/tickets", login(TestAccounts.CITY_ADMIN_HYD)).andExpect(status().isForbidden());

        // Support sees all and replies
        get("/api/admin/support/tickets?status=OPEN", support).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == " + id + ")]").exists());
        postJson("/api/admin/support/tickets/" + id + "/reply", support, Map.of("message", "We are checking with the bank"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.fromStaff").value(true));
        get("/api/support/tickets/" + id, customer)
                .andExpect(jsonPath("$.ticket.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.messages.length()").value(2))
                .andExpect(jsonPath("$.messages[1].message").value("We are checking with the bank"));

        // Resolve, then the customer replies (reopens), then closes
        postJson("/api/admin/support/tickets/" + id + "/status", support, Map.of("status", "RESOLVED", "note", "Refund done"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RESOLVED"));
        postJson("/api/support/tickets/" + id + "/messages", customer, Map.of("message", "Still not in my bank"))
                .andExpect(status().isOk());
        get("/api/support/tickets/" + id, customer).andExpect(jsonPath("$.ticket.status").value("OPEN"));
        postJson("/api/support/tickets/" + id + "/close", customer, null).andExpect(jsonPath("$.status").value("CLOSED"));
        postJson("/api/support/tickets/" + id + "/messages", customer, Map.of("message", "again"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TICKET_CLOSED"));

        // Audit trail and notification for the customer
        get("/api/admin/audit-logs?entityType=SUPPORT_TICKET&entityId=" + id, support)
                .andExpect(jsonPath("$.content[?(@.action == 'TICKET_STATUS_CHANGED')]").exists());
        get("/api/notifications", customer).andExpect(jsonPath("$.content[?(@.code == 'SUPPORT_UPDATE')]").exists());
    }

    @Test
    void driverTicketNeedsDriverRoleAndCategoryIsChecked() throws Exception {
        String customer = login(TestAccounts.CUSTOMER_3);
        postJson("/api/support/tickets", customer, Map.of("category", "EARNINGS", "subject", "x", "description", "y", "asRole", "DRIVER"))
                .andExpect(status().isForbidden());
        postJson("/api/support/tickets", customer, Map.of("category", "NOPE", "subject", "x", "description", "y"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_CATEGORY"));
    }

    @Test
    void assignOnlyToSupportStaff() throws Exception {
        String customer = login(TestAccounts.CUSTOMER_3);
        String admin = login(TestAccounts.SUPER_ADMIN);
        long id = readLong(postJson("/api/support/tickets", customer, Map.of("category", "PAYMENT", "subject", "Paid twice",
                "description", "Money taken twice")), "$.id");
        long customerId = readLong(get("/api/me", customer), "$.id");
        postJson("/api/admin/support/tickets/" + id + "/assign", admin, Map.of("assigneeId", customerId, "reason", "x"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("NOT_SUPPORT_STAFF"));
        long adminId = readLong(get("/api/me", admin), "$.id");
        postJson("/api/admin/support/tickets/" + id + "/assign", admin, Map.of("reason", "taking it"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.assignedTo").value(adminId));
    }
}
