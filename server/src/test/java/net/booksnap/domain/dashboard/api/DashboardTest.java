package net.booksnap.domain.dashboard.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <p><strong>Needs the development database up</strong> ({@code docker compose up -d db}).
 *
 * <p>{@code @Transactional}: the borrowing inserted here writes to the append-only
 * {@code lifecycle_event} through a trigger, so nothing may commit.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DashboardTest {

    private static final String COUNTERS = "/api/v1/dashboard/counters";
    private static final String OVERDUE_LOANS = "/api/v1/dashboard/overdue-loans";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("US-01: the dashboard data is refused to a student")
    void refusesTheCountersToAStudent() throws Exception {
        mockMvc.perform(get(COUNTERS).with(user("student@booksnap.net").roles("USER")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("US-01: the dashboard data is refused without a session")
    void refusesTheCountersWithoutASession() throws Exception {
        mockMvc.perform(get(COUNTERS))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("an unknown library is not found")
    void unknownLibraryIsNotFound() throws Exception {
        mockMvc.perform(get(COUNTERS).param("libraryId", "999999999")
                        .with(user("librarian@booksnap.net").roles("LIBRARIAN")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("an unknown library has no overdue loans to list")
    void unknownLibraryHasNoOverdueLoansToList() throws Exception {
        mockMvc.perform(get(OVERDUE_LOANS).param("libraryId", "999999999")
                        .with(user("librarian@booksnap.net").roles("LIBRARIAN")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("without a library, the counters cover every library")
    void withoutALibraryTheCountersCoverEveryLibrary() throws Exception {
        long before = loansInProgress();

        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Long libraryId = jdbcTemplate.queryForObject(
                "INSERT INTO library (name) VALUES (?) RETURNING id", Long.class, "Dashboard " + suffix);
        Long bookId = jdbcTemplate.queryForObject("SELECT id FROM book ORDER BY id LIMIT 1", Long.class);
        Long copyId = jdbcTemplate.queryForObject(
                "INSERT INTO copy (book_id, section_name, identification_code, library_id, status) "
                        + "VALUES (?, 'Fiction', ?, ?, 'available') RETURNING id",
                Long.class, bookId, "DSH-" + suffix, libraryId);
        Long studentId = jdbcTemplate.queryForObject(
                "INSERT INTO users (first_name, last_name, email) VALUES ('Dash', 'Board', ?) RETURNING id",
                Long.class, "dashboard-" + suffix + "@example.com");
        jdbcTemplate.update(
                "INSERT INTO borrowing (copy_id, user_id, status, start_date, end_date) "
                        + "VALUES (?, ?, 'borrowed', current_date, current_date + 14)",
                copyId, studentId);

        assertThat(loansInProgress()).isEqualTo(before + 1);
    }

    private long loansInProgress() throws Exception {
        String body = mockMvc.perform(get(COUNTERS).with(user("librarian@booksnap.net").roles("LIBRARIAN")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return new ObjectMapper().readTree(body).get("loansInProgress").asLong();
    }
}
