package net.booksnap.domain.user.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import net.booksnap.domain.hold.Hold;
import net.booksnap.domain.hold.Status;
import net.booksnap.domain.hold.repository.HoldRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <p><strong>Needs the development database up</strong> ({@code docker compose up -d db}).
 *
 * <p>Stands for a return that promotes the account's pending hold between the moment the
 * deactivation reads its holds and the moment it writes them.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DeactivationHoldRaceTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @MockitoSpyBean
    private HoldRepository holdRepository;

    @Test
    void aHoldPromotedWhileTheDeactivationReadsItIsExpiredAsActive() throws Exception {
        long student = jdbcTemplate.queryForObject(
                "INSERT INTO users (first_name, last_name, email) VALUES ('Race', 'Probe', ?) RETURNING id",
                Long.class, "us05-race-" + UUID.randomUUID() + "@example.com");
        long libraryId = jdbcTemplate.queryForObject("SELECT id FROM library ORDER BY id LIMIT 1", Long.class);
        String suffix = UUID.randomUUID().toString();
        JsonNode book = new ObjectMapper().readTree(mockMvc.perform(post("/api/v1/books")
                        .with(user("admin@booksnap.net").roles("ADMIN"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "US05 race %s", "isFiction": true, "genres": ["US05 Race %s"],
                                 "authors": ["US05 Race %s"], "libraryId": %d, "sectionName": "Fiction"}
                                """.formatted(suffix, suffix, suffix, libraryId)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        long bookId = book.get("bookId").asLong();
        long copyId = book.get("copyId").asLong();
        long holdId = jdbcTemplate.queryForObject(
                "INSERT INTO hold (book_id, library_id, user_id, status, created_date) "
                        + "VALUES (?, ?, ?, 'pending', now() - interval '1 hour') RETURNING id",
                Long.class, bookId, libraryId, student);
        entityManager.flush();
        entityManager.clear();

        doAnswer(invocation -> {
            List<Hold> stale = entityManager.createQuery(
                            "SELECT h FROM Hold h WHERE h.user.id = :userId AND h.status IN :statuses", Hold.class)
                    .setParameter("userId", student)
                    .setParameter("statuses", invocation.<Collection<Status>>getArgument(1))
                    .getResultList();
            jdbcTemplate.update("UPDATE hold SET status = 'active', copy_id = ?, start_date = current_date, "
                    + "end_date = current_date + 7 WHERE id = ?", copyId, holdId);
            return stale;
        }).when(holdRepository).findByUserIdAndStatusInOrderByCreatedDateAsc(eq(student), any());

        mockMvc.perform(post("/api/v1/users/" + student + "/deactivate")
                        .with(user("admin@booksnap.net").roles("ADMIN"))
                        .with(csrf()))
                .andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();
        assertThat(jdbcTemplate.queryForObject("SELECT status::text FROM hold WHERE id = ?", String.class, holdId))
                .isEqualTo("expired");
        assertThat(jdbcTemplate.queryForObject("SELECT status::text FROM copy WHERE id = ?", String.class, copyId))
                .isEqualTo("available");
    }
}
