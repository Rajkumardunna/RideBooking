package com.ridebokking;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.ridebokking.security.RateLimitFilter;
import com.ridebokking.testdata.TestAccounts;
import java.util.Map;
import net.minidev.json.JSONValue;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Starts the full backend with a fresh embedded PostgreSQL (random port, temporary folder)
 * and the testing seed data. All integration tests share one started application.
 */
@SpringBootTest(properties = {
        // Parallel builds pass -Drb.test.pgdir=.runtime/pgtest-x so they do not share one cluster.
        "rb.db.embedded-data-dir=${rb.test.pgdir:.runtime/pgtest}",
        "rb.db.embedded-template-dir=${rb.test.pgtemplate:D:/DevTools/pgdata/template}",
        "rb.db.embedded-port=0",
        "rb.db.embedded-clean=false",
        "rb.db.embedded-database=ridebokking_it",
        "rb.db.embedded-fresh-database=true",
        // Tests never call the online address service; known places only.
        "rb.geocoding.provider=none",
        // Webhook signature checks are tested with this throw-away secret (no real Razorpay account).
        "rb.payment.razorpay.webhook-secret=test-only-webhook-secret"
})
@AutoConfigureMockMvc
@ActiveProfiles("testing")
public abstract class IntegrationTestBase {

    @Autowired protected MockMvc mvc;
    @Autowired private RateLimitFilter rateLimit;
    @Autowired private com.ridebokking.auth.AuthService authService;

    @BeforeEach
    void resetRateLimit() {
        rateLimit.reset();
        authService.clearLoginFailures();
    }

    protected static String json(Object o) {
        return JSONValue.toJSONString(o);
    }

    protected String login(String phone) throws Exception {
        MvcResult r = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("phone", phone, "password", TestAccounts.PASSWORD))))
                .andExpect(status().isOk()).andReturn();
        return JsonPath.read(r.getResponse().getContentAsString(), "$.accessToken");
    }

    protected ResultActions call(MockHttpServletRequestBuilder b, String token, Object body) throws Exception {
        if (token != null) b.header("Authorization", "Bearer " + token);
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(body instanceof String s ? s : json(body));
        return mvc.perform(b);
    }

    protected ResultActions get(String url, String token) throws Exception { return call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url), token, null); }
    protected ResultActions postJson(String url, String token, Object body) throws Exception { return call(post(url), token, body); }
    protected ResultActions putJson(String url, String token, Object body) throws Exception { return call(put(url), token, body); }
    protected ResultActions deleteJson(String url, String token, Object body) throws Exception { return call(delete(url), token, body); }

    /** The newest code of a number, from the key-protected look-up (admin codes are never in the send answer). */
    protected String devCode(String phone, String purpose) throws Exception {
        return read(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/api/dev/otp?phone=" + phone + "&purpose=" + purpose).header("X-RB-Dev-Key", "testing-dev-key"))
                .andExpect(status().isOk()), "$.otp");
    }

    protected static <T> T read(ResultActions r, String path) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), path);
    }

    protected static long readLong(ResultActions r, String path) throws Exception {
        Object o = read(r, path);
        return ((Number) o).longValue();
    }
}
