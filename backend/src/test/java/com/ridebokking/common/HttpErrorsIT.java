package com.ridebokking.common;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import org.junit.jupiter.api.Test;

/** Client mistakes get a 4xx answer that says what is wrong, never a 500 "Something went wrong". */
class HttpErrorsIT extends IntegrationTestBase {

    @Test
    void wrongMethodIs405() throws Exception {
        get("/api/public/bus/search", null).andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
        get("/api/public/localride/estimate", null).andExpect(status().isMethodNotAllowed());
    }

    @Test
    void nonJsonBodyIs415() throws Exception {
        mvc.perform(post("/api/public/bus/search").contentType("text/plain").content("x"))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }
}
