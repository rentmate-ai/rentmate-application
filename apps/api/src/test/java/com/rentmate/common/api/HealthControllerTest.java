package com.rentmate.common.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rentmate.auth.JwtAuthenticationFilter;
import com.rentmate.auth.JwtService;
import com.rentmate.auth.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(
        controllers = HealthController.class,
        properties = {"rentmate.mongo.enabled=false", "mongock.enabled=false"})
@Import({SecurityConfig.class, JwtService.class, JwtAuthenticationFilter.class})
class HealthControllerTest {

    @Autowired private MockMvc mockMvc;

    @Test
    void returnsOkHealthEnvelopeWithRequestId() throws Exception {
        mockMvc
                .perform(get("/api/v1/health").header("X-Request-Id", "req-test-123"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-Id", "req-test-123"))
                .andExpect(jsonPath("$.data.service").value("rentmate-api"))
                .andExpect(jsonPath("$.data.status").value("UP"))
                .andExpect(jsonPath("$.data.database").value("mongodb"))
                .andExpect(jsonPath("$.meta.requestId").value("req-test-123"));
    }
}
