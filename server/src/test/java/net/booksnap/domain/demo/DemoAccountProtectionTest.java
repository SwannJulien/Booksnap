package net.booksnap.domain.demo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <p><strong>Needs the development database up</strong> ({@code docker compose up -d db}), loaded
 * with the demo dataset ({@code server/scripts/reset-dev-db.sh}).
 *
 * <p>{@code @Transactional}: {@code lifecycle_event} is append-only, so everything a test
 * writes must be rolled back. MockMvc shares the test's {@code EntityManager}, so
 * {@link #afterWrite()} stands in for the boundary between two real requests.
 */
@SpringBootTest(properties = "booksnap.demo.enabled=true")
@AutoConfigureMockMvc
@Transactional
class DemoAccountProtectionTest {

    private static final String DEMO_ADMIN = "admin@example.com";
    private static final String DEMO_LIBRARIAN = "librarian@example.com";
    private static final String DEMO_LIBRARIAN_PASSWORD = "booksnap-librarian";
    private static final String OTHER_LIBRARIAN = "marta.ruiz@example.com";
    private static final String REFUSAL = "Demo accounts cannot be changed.";
    private static final int LOCKED = 423;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private UserRepository userRepository;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("feat-12: the refusal of a demo account is explained by the API (edit)")
    void refusesToEditADemoAccount() throws Exception {
        long librarian = idOf(DEMO_LIBRARIAN);

        expectRefusal(librarian, asDemoAdmin(put(account(librarian)))
                .content("""
                        {"firstName": "Demo", "lastName": "Librarian", "email": "someone@example.com"}
                        """));
    }

    @Test
    @DisplayName("feat-12: the refusal of a demo account is explained by the API (role)")
    void refusesToChangeTheRoleOfADemoAccount() throws Exception {
        long librarian = idOf(DEMO_LIBRARIAN);

        expectRefusal(librarian, asDemoAdmin(put(account(librarian) + "/role"))
                .content("{\"role\": \"admin\"}"));
    }

    @Test
    @DisplayName("feat-12: the refusal of a demo account is explained by the API (deactivate)")
    void refusesToDeactivateADemoAccount() throws Exception {
        long librarian = idOf(DEMO_LIBRARIAN);

        expectRefusal(librarian, asDemoAdmin(post(account(librarian) + "/deactivate")));
    }

    @Test
    @DisplayName("feat-12: the refusal of a demo account is explained by the API (delete)")
    void refusesToDeleteADemoAccount() throws Exception {
        long librarian = idOf(DEMO_LIBRARIAN);
        // Otherwise a 409 "account used" refusal would hide a missing protection.
        markNeverSignedIn(librarian);

        expectRefusal(librarian, asDemoAdmin(delete(account(librarian))));

        assertThat(exists(librarian)).isTrue();
    }

    @Test
    @DisplayName("feat-12: the refusal of a demo account is explained by the API (password)")
    void refusesToChangeThePasswordOfADemoAccount() throws Exception {
        long librarian = idOf(DEMO_LIBRARIAN);

        expectRefusal(librarian, as(post("/api/v1/auth/password"), DEMO_LIBRARIAN)
                .content("""
                        {"currentPassword": "%s", "newPassword": "a-brand-new-password"}
                        """.formatted(DEMO_LIBRARIAN_PASSWORD)));
    }

    @Test
    @DisplayName("feat-12: in demo mode, a librarian who is not a demo account is deactivated as usual")
    void otherLibrarianIsDeactivatedAsUsual() throws Exception {
        long marta = idOf(OTHER_LIBRARIAN);

        JsonNode account = json(asDemoAdmin(post(account(marta) + "/deactivate")), 200);

        assertThat(account.get("active").asBoolean()).isFalse();
        afterWrite();
        assertThat(jdbcTemplate.queryForObject("SELECT is_active FROM users WHERE id = ?", Boolean.class, marta))
                .isFalse();
    }

    @Test
    @DisplayName("feat-12: in demo mode, an account a visitor created with a demo account's name is not protected")
    void copycatAccountIsNotProtected() throws Exception {
        long copycat = json(asDemoAdmin(post("/api/v1/users"))
                .content("""
                        {"role": "librarian", "firstName": "Demo", "lastName": "Librarian",
                         "email": "copycat@example.com"}
                        """), 201)
                .get("id").asLong();
        afterWrite();

        json(asDemoAdmin(put(account(copycat)))
                .content("""
                        {"firstName": "Demo", "lastName": "Librarian", "email": "copycat2@example.com"}
                        """), 200);

        afterWrite();
        assertThat(jdbcTemplate.queryForObject("SELECT email FROM users WHERE id = ?", String.class, copycat))
                .isEqualTo("copycat2@example.com");
    }

    private void expectRefusal(long userId, MockHttpServletRequestBuilder request) throws Exception {
        afterWrite();
        Map<String, Object> before = footprint(userId);

        JsonNode error = json(request, LOCKED);

        assertThat(error.get("status").asInt()).isEqualTo(LOCKED);
        assertThat(error.get("message").asText()).isEqualTo(REFUSAL);
        afterWrite();
        assertThat(footprint(userId)).isEqualTo(before);
    }

    private Map<String, Object> footprint(long userId) {
        return jdbcTemplate.queryForMap(
                "SELECT u.email::text AS email, u.first_name, u.last_name, u.role::text AS role, u.is_active, "
                        + "u.last_modified_by, u.last_modified_date, "
                        + "(SELECT password_hash FROM auth_identity WHERE user_id = u.id AND provider = 'local') "
                        + "AS password_hash, "
                        + "(SELECT count(*) FROM lifecycle_event) AS journal "
                        + "FROM users u WHERE u.id = ?",
                userId);
    }

    private long idOf(String email) {
        return userRepository.findByEmail(email).orElseThrow().getId();
    }

    private void markNeverSignedIn(long userId) {
        entityManager.flush();
        jdbcTemplate.update("UPDATE users SET last_login = NULL WHERE id = ?", userId);
        entityManager.clear();
    }

    private boolean exists(long userId) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM users WHERE id = ?", Long.class, userId) == 1;
    }

    private void afterWrite() {
        entityManager.flush();
        entityManager.clear();
    }

    private static String account(long userId) {
        return "/api/v1/users/" + userId;
    }

    private JsonNode json(MockHttpServletRequestBuilder request, int expectedStatus) throws Exception {
        String body = mockMvc.perform(request)
                .andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    private MockHttpServletRequestBuilder asDemoAdmin(MockHttpServletRequestBuilder request) {
        return as(request, DEMO_ADMIN);
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String email) {
        AuthenticatedUser principal = new AuthenticatedUser(userRepository.findByEmail(email).orElseThrow(), "irrelevant");
        return request
                .with(user(principal))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON);
    }
}
