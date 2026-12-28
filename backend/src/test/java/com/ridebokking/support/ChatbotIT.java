package com.ridebokking.support;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.testdata.TestAccounts;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ChatbotIT extends IntegrationTestBase {

    @Test
    void customerGetsRoleSpecificAnswersInEnglishAndTelugu() throws Exception {
        String c = login(TestAccounts.CUSTOMER_MALE);
        postJson("/api/chatbot/ask", c, Map.of("message", "When will I get my refund?"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matched").value(true))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.topic").value("REFUND"))
                .andExpect(jsonPath("$.suggestedCategory").value("REFUND"));
        postJson("/api/chatbot/ask", c, Map.of("message", "నా రీఫండ్ ఎప్పుడు వస్తుంది", "language", "te"))
                .andExpect(jsonPath("$.matched").value(true))
                .andExpect(jsonPath("$.topic").value("REFUND"))
                .andExpect(jsonPath("$.language").value("te"))
                .andExpect(jsonPath("$.answer").value(containsString("రీఫండ్")));
        postJson("/api/chatbot/ask", c, Map.of("message", "How to cancel my ticket", "language", "hi"))
                .andExpect(jsonPath("$.topic").value("CANCELLATION"));
        // "ticket" alone is the ticket topic, but it does not win over what the question is about
        Map<String, String> te = Map.of("టికెట్ రద్దు", "CANCELLATION", "నా టికెట్ రద్దు చేయాలి", "CANCELLATION", "టికెట్ రీఫండ్", "REFUND", "నా టికెట్", "TICKET");
        for (var q : te.entrySet()) {
            postJson("/api/chatbot/ask", c, Map.of("message", q.getKey(), "language", "te")).andExpect(jsonPath("$.topic").value(q.getValue()));
        }
        postJson("/api/chatbot/ask", c, Map.of("message", "टिकट रद्द करना है", "language", "hi")).andExpect(jsonPath("$.topic").value("CANCELLATION"));
    }

    @Test
    void unknownQuestionOffersSupportTicketInUsersLanguage() throws Exception {
        String c = login(TestAccounts.CUSTOMER_MALE);
        postJson("/api/chatbot/ask", c, Map.of("message", "xyzzy plugh"))
                .andExpect(jsonPath("$.matched").value(false))
                .andExpect(jsonPath("$.offerTicket").value(true))
                .andExpect(jsonPath("$.answer").value(containsString("support ticket")));
        postJson("/api/chatbot/ask", c, Map.of("message", "xyzzy plugh", "language", "te"))
                .andExpect(jsonPath("$.answer").value(containsString("సపోర్ట్ టికెట్")));
    }

    @Test
    void rolesAreEnforced() throws Exception {
        String c = login(TestAccounts.CUSTOMER_MALE);
        postJson("/api/chatbot/ask", c, Map.of("message", "my earnings", "role", "DRIVER")).andExpect(status().isForbidden());
        postJson("/api/chatbot/ask", c, Map.of("message", "revenue report", "role", "ADMIN")).andExpect(status().isForbidden());
        String admin = login(TestAccounts.SUPPORT_ADMIN);
        postJson("/api/chatbot/ask", admin, Map.of("message", "show me the revenue report"))
                .andExpect(jsonPath("$.role").value("ADMIN")).andExpect(jsonPath("$.topic").value("REPORTS"));
        get("/api/chatbot/topics?language=te", c).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].languageCode").value("te"));
    }

    @Test
    void adminManagesAnswers() throws Exception {
        String support = login(TestAccounts.SUPPORT_ADMIN);
        Map<String, Object> body = Map.of("role", "CUSTOMER", "topic", "LUGGAGE", "languageCode", "en",
                "keywords", "luggage,bag,baggage", "answer", "Each passenger may carry 15 kg on most buses.", "reason", "New FAQ");
        postJson("/api/admin/chatbot/intents", support, body).andExpect(status().isForbidden());
        String admin = login(TestAccounts.SUPER_ADMIN);
        long id = readLong(postJson("/api/admin/chatbot/intents", admin, body).andExpect(status().isOk()), "$.id");
        postJson("/api/chatbot/ask", login(TestAccounts.CUSTOMER_3), Map.of("message", "How much luggage can I take"))
                .andExpect(jsonPath("$.topic").value("LUGGAGE"));
        deleteJson("/api/admin/chatbot/intents/" + id, admin, Map.of("reason", "cleanup")).andExpect(status().isOk());
        get("/api/admin/audit-logs?entityType=CHATBOT_INTENT&entityId=" + id, admin)
                .andExpect(jsonPath("$.content.length()").value(2));
    }
}
