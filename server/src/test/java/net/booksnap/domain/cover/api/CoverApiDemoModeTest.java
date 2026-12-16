package net.booksnap.domain.cover.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import net.booksnap.domain.openlibrary.OpenLibraryStub;
import org.junit.jupiter.api.BeforeEach;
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

import java.sql.Timestamp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * <p><strong>Needs the development database up</strong> ({@code docker compose up -d db}), loaded
 * with the demo dataset. {@code @Transactional}: the cover rows a test writes are rolled back.
 */
@SpringBootTest(properties = "booksnap.demo.enabled=true")
@AutoConfigureMockMvc
@Transactional
class CoverApiDemoModeTest {

    private static final String DEMO_LIBRARIAN = "librarian@example.com";
    private static final String ISBN = "9780140328721";
    private static final String REFUSAL = "Covers cannot be changed in demo mode.";
    private static final int LOCKED = 423;
    private static final int METHOD_NOT_ALLOWED = 405;
    private static final byte[] STORED_COVER = {1, 2, 3};

    private record StoredCover(byte[] image, String contentType, Timestamp lastModifiedDate) {}

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void storeACover() {
        jdbcTemplate.update("INSERT INTO cover (isbn, image, content_type) VALUES (?, ?, 'image/jpeg') "
                + "ON CONFLICT (isbn) DO UPDATE SET image = EXCLUDED.image", ISBN, STORED_COVER);
    }

    @Test
    @DisplayName("feat-12: in demo mode, the server refuses a cover sent from a file")
    void refusesACoverSentFromAFile() throws Exception {
        StoredCover before = storedCover();

        MvcResult result = mockMvc.perform(post("/api/v1/covers")
                        .param("isbn", ISBN)
                        .contentType(MediaType.IMAGE_JPEG)
                        .content(OpenLibraryStub.jpeg())
                        .with(csrf())
                        .with(user(DEMO_LIBRARIAN).roles("LIBRARIAN")))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(LOCKED);
        JsonNode error = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(error.get("status").asInt()).isEqualTo(LOCKED);
        assertThat(error.get("message").asText()).isEqualTo(REFUSAL);
        entityManager.flush();
        StoredCover after = storedCover();
        assertThat(after.image()).isEqualTo(before.image());
        assertThat(after.contentType()).isEqualTo(before.contentType());
        assertThat(after.lastModifiedDate()).isEqualTo(before.lastModifiedDate());
    }

    @Test
    @DisplayName("feat-12: deleting a cover through the API no longer exists (demo mode)")
    void deletingACoverIsNotAllowed() throws Exception {
        MvcResult result = mockMvc.perform(delete("/api/v1/covers/" + ISBN)
                        .with(csrf())
                        .with(user(DEMO_LIBRARIAN).roles("LIBRARIAN")))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(METHOD_NOT_ALLOWED);
        String body = result.getResponse().getContentAsString();
        JsonNode error = objectMapper.readTree(body);
        assertThat(error.get("status").asInt()).isEqualTo(METHOD_NOT_ALLOWED);
        assertThat(error.get("path").asText()).isEqualTo("/api/v1/covers/" + ISBN);
        assertThat(error.has("trace")).isFalse();
        assertThat(body).doesNotContain("Exception");
        entityManager.flush();
        assertThat(storedCover().image()).isEqualTo(STORED_COVER);
    }

    private StoredCover storedCover() {
        return jdbcTemplate.queryForObject(
                "SELECT image, content_type, last_modified_date FROM cover WHERE isbn = ?",
                (row, i) -> new StoredCover(row.getBytes("image"), row.getString("content_type"),
                        row.getTimestamp("last_modified_date")),
                ISBN);
    }
}
