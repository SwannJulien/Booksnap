package net.booksnap.domain.demo.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <p><strong>Needs the development database up</strong> ({@code docker compose up -d db}).
 * Reads only.
 *
 * <p>A fresh context: a test that sends {@code with(user(...))} leaves a test wrapper around the
 * filter chain's {@code SecurityContextRepository} of the context it ran in, and a later request
 * through that chain is then given a session.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_CLASS)
class DemoModeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("feat-12: without configuration, demo mode is disabled")
    void demoModeIsDisabledByDefault() throws Exception {
        String body = mockMvc.perform(get("/api/v1/demo-mode"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.accounts").isEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(body).doesNotContain("@").doesNotContain("booksnap-");
    }

    @Test
    void opensNoSessionAndNeedsNoCsrfToken() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/demo-mode"))
                .andExpect(status().isOk())
                .andExpect(cookie().doesNotExist("JSESSIONID"))
                .andReturn();

        assertThat(result.getRequest().getSession(false)).isNull();
    }
}
