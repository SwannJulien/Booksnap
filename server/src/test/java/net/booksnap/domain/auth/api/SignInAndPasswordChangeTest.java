package net.booksnap.domain.auth.api;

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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <p><strong>Needs the development database up</strong> ({@code docker compose up -d db}), loaded
 * with the demo dataset ({@code server/scripts/reset-dev-db.sh}).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SignInAndPasswordChangeTest {

    private static final String LIBRARIAN = "librarian@example.com";
    private static final String LIBRARIAN_PASSWORD = "booksnap-librarian";
    private static final String INVALID_CREDENTIALS = "Invalid email or password";
    private static final String PASSWORD_HASH = "SELECT password_hash FROM auth_identity "
            + "WHERE provider = 'local' AND user_id = (SELECT id FROM users WHERE email = ?)";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("feat-12: a new password over 64 characters is refused with its message")
    void newPasswordOver64IsRefused() throws Exception {
        changePassword(LIBRARIAN_PASSWORD, letters(65))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Password must be at most 64 characters long"));

        login(LIBRARIAN, LIBRARIAN_PASSWORD).andExpect(status().isOk());
    }

    @Test
    @DisplayName("feat-12: a new password of 64 characters is accepted")
    void newPasswordOf64IsAccepted() throws Exception {
        String newPassword = letters(64);

        changePassword(LIBRARIAN_PASSWORD, newPassword).andExpect(status().isNoContent());

        login(LIBRARIAN, newPassword).andExpect(status().isOk());
    }

    @Test
    @DisplayName("feat-12: a new password over 72 bytes is refused even under 64 characters")
    void newPasswordOver72BytesIsRefused() throws Exception {
        changePassword(LIBRARIAN_PASSWORD, "é".repeat(40))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Password must be at most 72 bytes long; accented letters count as two"));
    }

    @Test
    @DisplayName("feat-12: a current password over 72 bytes is an incorrect current password")
    void currentPasswordOver72BytesIsIncorrect() throws Exception {
        String hashBefore = jdbcTemplate.queryForObject(PASSWORD_HASH, String.class, LIBRARIAN);

        changePassword(letters(73), "a-brand-new-password")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Current password is incorrect"));

        entityManager.flush();
        assertThat(jdbcTemplate.queryForObject(PASSWORD_HASH, String.class, LIBRARIAN)).isEqualTo(hashBefore);
    }

    @Test
    @DisplayName("feat-12: a sign-in with a password over 72 bytes is an incorrect credential")
    void signInWithPasswordOver72BytesIsRefused() throws Exception {
        login(LIBRARIAN, letters(73))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value(INVALID_CREDENTIALS));
    }

    @Test
    @DisplayName("feat-12: a sign-in with an email over 254 characters is an incorrect credential")
    void signInWithEmailOver254IsRefused() throws Exception {
        String email = letters(64) + "@" + letters(63) + "." + letters(63) + "." + letters(62);

        login(email, LIBRARIAN_PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value(INVALID_CREDENTIALS));
    }

    @Test
    @DisplayName("feat-12: an existing password of 65 to 72 characters still signs in")
    void existingPasswordOf70CharactersStillSignsIn() throws Exception {
        String password = letters(70);
        jdbcTemplate.update("UPDATE auth_identity SET password_hash = ? WHERE provider = 'local' "
                        + "AND user_id = (SELECT id FROM users WHERE email = ?)",
                passwordEncoder.encode(password), LIBRARIAN);

        login(LIBRARIAN, password).andExpect(status().isOk());
    }

    private ResultActions changePassword(String currentPassword, String newPassword) throws Exception {
        AuthenticatedUser principal =
                new AuthenticatedUser(userRepository.findByEmail(LIBRARIAN).orElseThrow(), "irrelevant");
        return mockMvc.perform(post("/api/v1/auth/password")
                .with(user(principal))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .characterEncoding(StandardCharsets.UTF_8)
                .content(objectMapper.writeValueAsString(
                        Map.of("currentPassword", currentPassword, "newPassword", newPassword))));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))));
    }

    private static String letters(int length) {
        StringBuilder text = new StringBuilder();
        while (text.length() < length) {
            for (char c : UUID.randomUUID().toString().replace("-", "").toCharArray()) {
                text.append(Character.isDigit(c) ? (char) ('g' + (c - '0')) : c);
            }
        }
        return text.substring(0, length);
    }
}
