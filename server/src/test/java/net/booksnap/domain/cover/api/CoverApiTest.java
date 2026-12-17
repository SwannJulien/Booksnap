package net.booksnap.domain.cover.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import net.booksnap.domain.openlibrary.OpenLibraryStub;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <p><strong>Needs the development database up</strong> ({@code docker compose up -d db}).
 * {@code @Transactional}: the cover rows a test writes are rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CoverApiTest {

    private static final String LIBRARIAN = "librarian@example.com";
    private static final String ISBN = "9780140328721";
    private static final int METHOD_NOT_ALLOWED = 405;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("feat-12: outside demo mode, the server accepts a cover sent from a file")
    void acceptsACoverSentFromAFile() throws Exception {
        byte[] cover = OpenLibraryStub.jpeg();

        mockMvc.perform(post("/api/v1/covers")
                        .param("isbn", ISBN)
                        .contentType(MediaType.IMAGE_JPEG)
                        .content(cover)
                        .with(csrf())
                        .with(user(LIBRARIAN).roles("LIBRARIAN")))
                .andExpect(status().isCreated());

        entityManager.flush();
        assertThat(jdbcTemplate.queryForObject("SELECT image FROM cover WHERE isbn = ?", byte[].class, ISBN))
                .isEqualTo(cover);
    }

    @Test
    @DisplayName("feat-12: the ISBN of an uploaded cover has 10 or 13 characters")
    void refusesACoverWhoseIsbnHasFourteenCharacters() throws Exception {
        long coversBefore = jdbcTemplate.queryForObject("SELECT count(*) FROM cover", Long.class);

        MvcResult result = mockMvc.perform(post("/api/v1/covers")
                        .param("isbn", "97801403287210")
                        .contentType(MediaType.IMAGE_JPEG)
                        .content(OpenLibraryStub.jpeg())
                        .with(csrf())
                        .with(user(LIBRARIAN).roles("LIBRARIAN")))
                .andExpect(status().isBadRequest())
                .andReturn();

        JsonNode error = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(error.get("status").asInt()).isEqualTo(400);
        assertThat(error.get("message").asText()).isEqualTo("ISBN must be 10 or 13 characters long.");
        assertThat(error.get("path").asText()).isEqualTo("/api/v1/covers");
        entityManager.flush();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM cover", Long.class)).isEqualTo(coversBefore);
    }

    @Test
    @DisplayName("feat-12: deleting a cover through the API no longer exists (outside demo mode)")
    void deletingACoverIsNotAllowed() throws Exception {
        byte[] stored = {1, 2, 3};
        jdbcTemplate.update("INSERT INTO cover (isbn, image, content_type) VALUES (?, ?, 'image/jpeg') "
                + "ON CONFLICT (isbn) DO UPDATE SET image = EXCLUDED.image", ISBN, stored);

        MvcResult result = mockMvc.perform(delete("/api/v1/covers/" + ISBN)
                        .with(csrf())
                        .with(user(LIBRARIAN).roles("LIBRARIAN")))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(METHOD_NOT_ALLOWED);
        String body = result.getResponse().getContentAsString();
        JsonNode error = objectMapper.readTree(body);
        assertThat(error.get("status").asInt()).isEqualTo(METHOD_NOT_ALLOWED);
        assertThat(error.get("path").asText()).isEqualTo("/api/v1/covers/" + ISBN);
        assertThat(error.has("trace")).isFalse();
        assertThat(body).doesNotContain("Exception");
        entityManager.flush();
        assertThat(jdbcTemplate.queryForObject("SELECT image FROM cover WHERE isbn = ?", byte[].class, ISBN))
                .isEqualTo(stored);
    }
}
