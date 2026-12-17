package net.booksnap.domain.demo;

import jakarta.persistence.EntityManager;
import net.booksnap.domain.auth.service.AuthenticatedUser;
import net.booksnap.domain.user.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <p><strong>Needs the development database up</strong> ({@code docker compose up -d db}), loaded
 * with the demo dataset ({@code server/scripts/reset-dev-db.sh}).
 *
 * <p>{@code @Transactional}: {@code lifecycle_event} is append-only, so everything a test
 * writes must be rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DemoAccountProtectionDisabledTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private UserRepository userRepository;

    @Test
    @DisplayName("feat-12: outside demo mode, demo accounts can be changed like any other")
    void demoAccountsAreChangedLikeAnyOther() throws Exception {
        long librarian = userRepository.findByEmail("librarian@example.com").orElseThrow().getId();
        AuthenticatedUser admin = new AuthenticatedUser(
                userRepository.findByEmail("admin@example.com").orElseThrow(), "irrelevant");

        mockMvc.perform(put("/api/v1/users/" + librarian)
                        .with(user(admin))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName": "Renamed", "lastName": "Librarian", "email": "librarian@example.com"}
                                """))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();
        assertThat(jdbcTemplate.queryForObject("SELECT first_name FROM users WHERE id = ?", String.class, librarian))
                .isEqualTo("Renamed");
    }
}
