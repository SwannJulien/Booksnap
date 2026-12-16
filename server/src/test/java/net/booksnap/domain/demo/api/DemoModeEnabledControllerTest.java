package net.booksnap.domain.demo.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <p><strong>Needs the development database up</strong> ({@code docker compose up -d db}).
 * Reads only.
 */
@SpringBootTest(properties = "booksnap.demo.enabled=true")
@AutoConfigureMockMvc
class DemoModeEnabledControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("feat-12: in demo mode, the API gives the demo accounts without a session")
    void givesTheDemoAccountsWithoutASession() throws Exception {
        mockMvc.perform(get("/api/v1/demo-mode"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.accounts.length()").value(2))
                .andExpect(jsonPath("$.accounts[0].role").value("admin"))
                .andExpect(jsonPath("$.accounts[0].email").value("admin@example.com"))
                .andExpect(jsonPath("$.accounts[0].password").value("booksnap-admin"))
                .andExpect(jsonPath("$.accounts[1].role").value("librarian"))
                .andExpect(jsonPath("$.accounts[1].email").value("librarian@example.com"))
                .andExpect(jsonPath("$.accounts[1].password").value("booksnap-librarian"));
    }
}
