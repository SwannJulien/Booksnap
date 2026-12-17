package net.booksnap.domain.common.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.stream.Stream;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <p><strong>Needs the development database up</strong> ({@code docker compose up -d db}), loaded
 * with the demo dataset ({@code server/scripts/reset-dev-db.sh}).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SearchParameterLimitsTest {

    private static final String FIELDS_TOO_LONG = "Fields must be at most 255 characters.";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @ParameterizedTest(name = "{displayName} [{0}]")
    @MethodSource("searches")
    @DisplayName("feat-12: a search over 255 characters is refused with its message")
    void searchOver255IsRefused(String path, RequestPostProcessor principal) throws Exception {
        mockMvc.perform(get(path).param("q", letters(256)).with(principal))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Search must be at most 255 characters."))
                .andExpect(jsonPath("$.path").value(path));
    }

    @Test
    @DisplayName("feat-12: a search of 255 characters is accepted")
    void searchOf255IsAccepted() throws Exception {
        mockMvc.perform(get("/api/v1/books/search").param("q", letters(255)).with(librarian()))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("feat-12: a genre filter over 255 characters is refused with its message")
    void genreFilterOver255IsRefused() throws Exception {
        mockMvc.perform(get("/api/v1/books/search").param("genres", letters(256)).with(librarian()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Genre filters must be at most 255 characters."));
    }

    @Test
    @DisplayName("feat-12: a fields projection over 255 characters is refused with its message (book)")
    void fieldsOver255IsRefusedOnABook() throws Exception {
        Long bookId = jdbcTemplate.queryForObject(
                "SELECT id FROM book WHERE deleted_at IS NULL ORDER BY id LIMIT 1", Long.class);

        mockMvc.perform(get("/api/v1/books/" + bookId).param("fields", letters(256)).with(librarian()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(FIELDS_TOO_LONG));
    }

    @Test
    @DisplayName("feat-12: a fields projection over 255 characters is refused with its message (copy)")
    void fieldsOver255IsRefusedOnACopy() throws Exception {
        Long copyId = jdbcTemplate.queryForObject(
                "SELECT id FROM copy WHERE deleted_at IS NULL ORDER BY id LIMIT 1", Long.class);

        mockMvc.perform(get("/api/v1/copies/" + copyId).param("fields", letters(256)).with(librarian()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(FIELDS_TOO_LONG));
    }

    private static Stream<Arguments> searches() {
        return Stream.of(
                Arguments.of("/api/v1/books/search", librarian()),
                Arguments.of("/api/v1/borrowings", librarian()),
                Arguments.of("/api/v1/holds", librarian()),
                Arguments.of("/api/v1/users/search", librarian()),
                Arguments.of("/api/v1/genres/search", librarian()),
                Arguments.of("/api/v1/users", user("admin@example.com").roles("ADMIN")));
    }

    private static RequestPostProcessor librarian() {
        return user("librarian@example.com").roles("LIBRARIAN");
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
