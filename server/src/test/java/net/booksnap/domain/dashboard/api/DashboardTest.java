package net.booksnap.domain.dashboard.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <p><strong>Needs the development database up</strong> ({@code docker compose up -d db}).
 *
 * <p>{@code @Transactional}: the borrowing inserted here writes to the append-only
 * {@code lifecycle_event} through a trigger, so nothing may commit.
 *
 * <p>The book statistics read real loans dated 2026 in the development database: a test
 * that reads them without a library dates its loans in 2054, which has the same calendar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DashboardTest {

    private static final String COUNTERS = "/api/v1/dashboard/counters";
    private static final String OVERDUE_LOANS = "/api/v1/dashboard/overdue-loans";
    private static final String BOOK_STATISTICS = "/api/v1/dashboard/book-statistics";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private Clock clock;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);

    private Long studentId;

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

    @Test
    @DisplayName("US-03: a loan counts in the period it started")
    void aLoanCountsInThePeriodItStarted() throws Exception {
        today("2026-12-13");
        long library = createLibrary();
        long sapiens = createBook("Sapiens");
        borrow(copyOf(sapiens, library), "returned", "2026-11-28", "2026-12-05");

        JsonNode statistics = bookStatistics("month", library);

        assertThat(statistics.get("mostBorrowed")).isEmpty();
    }

    @Test
    @DisplayName("US-03: returned, overdue and lost loans count")
    void returnedOverdueAndLostLoansCount() throws Exception {
        today("2026-12-13");
        long library = createLibrary();
        long hobbit = createBook("The Hobbit");
        borrow(copyOf(hobbit, library), "borrowed", "2026-12-10", "2026-12-24");
        borrow(copyOf(hobbit, library), "returned", "2026-12-01", "2026-12-08");
        borrow(copyOf(hobbit, library), "overdue", "2026-12-01", "2026-12-08");
        borrow(copyOf(hobbit, library), "lost", "2026-12-02", "2026-12-09");

        JsonNode statistics = bookStatistics("month", library);

        assertThat(loansOf(statistics.get("mostBorrowed"), hobbit)).isEqualTo(4);
    }

    @Test
    @DisplayName("US-03: with the same number of loans, the most borrowed books are sorted by title")
    void sameNumberOfLoansSortsMostBorrowedByTitle() throws Exception {
        today("2026-12-13");
        long library = createLibrary();
        long sapiens = createBook("Sapiens");
        long harryPotter = createBook("Harry Potter");
        long sapiensCopy = copyOf(sapiens, library);
        long harryPotterCopy = copyOf(harryPotter, library);
        for (int loan = 0; loan < 2; loan++) {
            borrow(sapiensCopy, "returned", "2026-12-0" + (loan + 1), "2026-12-05");
            borrow(harryPotterCopy, "returned", "2026-12-0" + (loan + 1), "2026-12-05");
        }

        JsonNode statistics = bookStatistics("month", library);

        assertThat(bookIds(statistics.get("mostBorrowed"))).containsExactly(harryPotter, sapiens);
    }

    @Test
    @DisplayName("US-03: \"Most borrowed\" stops at 10 books")
    void mostBorrowedStopsAtTenBooks() throws Exception {
        today("2026-12-13");
        long library = createLibrary();
        IntStream.rangeClosed(1, 12).forEach(number -> {
            long book = createBook("Book %02d".formatted(number));
            borrow(copyOf(book, library), "returned", "2026-12-02", "2026-12-09");
        });

        JsonNode statistics = bookStatistics("month", library);

        assertThat(statistics.get("mostBorrowed")).hasSize(10);
    }

    @Test
    @DisplayName("US-03: changing the period recomputes the rankings")
    void changingThePeriodRecomputesTheRankings() throws Exception {
        today("2026-12-13");
        long library = createLibrary();
        long sapiens = createBook("Sapiens");
        long hobbit = createBook("The Hobbit");
        borrow(copyOf(sapiens, library), "returned", "2026-12-08", "2026-12-10");
        borrow(copyOf(hobbit, library), "returned", "2026-12-02", "2026-12-04");

        JsonNode statistics = bookStatistics("week", library);

        assertThat(bookIds(statistics.get("mostBorrowed"))).containsExactly(sapiens);
    }

    @Test
    @DisplayName("US-03: each period has its bounds")
    void eachPeriodHasItsBounds() throws Exception {
        today("2026-12-13");
        long library = createLibrary();
        long sapiens = createBook("Sapiens");
        long hobbit = createBook("The Hobbit");
        borrow(copyOf(sapiens, library), "returned", "2026-09-01", "2026-09-10");
        borrow(copyOf(hobbit, library), "returned", "2026-08-31", "2026-09-10");

        List<Long> schoolYear = bookIds(bookStatistics("school_year", library).get("mostBorrowed"));
        assertThat(schoolYear).contains(sapiens).doesNotContain(hobbit);

        assertThat(bookStatistics("quarter", library).get("mostBorrowed")).isEmpty();
    }

    @Test
    @DisplayName("US-03: early in the calendar year, the school year starts in September of the previous year")
    void earlyInTheCalendarYearTheSchoolYearStartsTheSeptemberBefore() throws Exception {
        today("2027-02-10");
        long library = createLibrary();
        long sapiens = createBook("Sapiens");
        borrow(copyOf(sapiens, library), "returned", "2026-10-05", "2026-10-19");

        JsonNode statistics = bookStatistics("school_year", library);

        assertThat(loansOf(statistics.get("mostBorrowed"), sapiens)).isEqualTo(1);
    }

    @Test
    @DisplayName("US-03: the week starts on Monday")
    void theWeekStartsOnMonday() throws Exception {
        today("2026-12-14");
        long library = createLibrary();
        long sapiens = createBook("Sapiens");
        long hobbit = createBook("The Hobbit");
        borrow(copyOf(sapiens, library), "borrowed", "2026-12-14", "2026-12-28");
        borrow(copyOf(hobbit, library), "borrowed", "2026-12-13", "2026-12-27");

        JsonNode statistics = bookStatistics("week", library);

        assertThat(bookIds(statistics.get("mostBorrowed"))).containsExactly(sapiens);
    }

    @Test
    @DisplayName("US-03: a book with no owned copy in the library is not among the least borrowed")
    void aBookWithNoOwnedCopyIsNotAmongTheLeastBorrowed() throws Exception {
        today("2026-12-13");
        long library = createLibrary();
        long seventeenEquations = createBook("Seventeen Equations");
        copyOf(seventeenEquations, library, "lost");
        copyOf(createBook("Life on Earth"), library, "available");

        JsonNode statistics = bookStatistics("month", library);

        assertThat(bookIds(statistics.get("leastBorrowed"))).doesNotContain(seventeenEquations);
        assertThat(statistics.get("notBorrowed").asLong()).isEqualTo(1);
    }

    @Test
    @DisplayName("US-03: the loans of a deleted copy count for its book")
    void theLoansOfADeletedCopyCountForItsBook() throws Exception {
        today("2026-12-13");
        long library = createLibrary();
        long hobbit = createBook("The Hobbit");
        long deletedCopy = copyOf(hobbit, library);
        borrow(deletedCopy, "returned", "2026-12-01", "2026-12-03");
        borrow(deletedCopy, "returned", "2026-12-04", "2026-12-06");
        jdbcTemplate.update("UPDATE copy SET deleted_at = now() WHERE id = ?", deletedCopy);
        borrow(copyOf(hobbit, library), "returned", "2026-12-07", "2026-12-09");

        JsonNode statistics = bookStatistics("month", library);

        assertThat(loansOf(statistics.get("mostBorrowed"), hobbit)).isEqualTo(3);
    }

    @Test
    @DisplayName("US-03: a deleted book appears in neither list")
    void aDeletedBookAppearsInNeitherList() throws Exception {
        today("2054-12-13");
        long library = createLibrary();
        long sapiens = createBook("Sapiens");
        long copy = copyOf(sapiens, library);
        for (int day = 1; day <= 5; day++) {
            borrow(copy, "returned", "2054-12-0" + day, "2054-12-0" + day);
        }
        jdbcTemplate.update("UPDATE book SET deleted_at = now() WHERE id = ?", sapiens);

        for (JsonNode statistics : List.of(bookStatistics("month", library), bookStatistics("month", null))) {
            assertThat(bookIds(statistics.get("mostBorrowed"))).doesNotContain(sapiens);
            assertThat(bookIds(statistics.get("leastBorrowed"))).doesNotContain(sapiens);
        }
    }

    @Test
    @DisplayName("US-03: the library choice filters both lists")
    void theLibraryChoiceFiltersBothLists() throws Exception {
        today("2054-12-13");
        long libraryA = createLibrary();
        long libraryB = createLibrary();
        long hobbit = createBook("The Hobbit");
        long sapiens = createBook("Sapiens");
        borrow(copyOf(hobbit, libraryA), "returned", "2054-12-01", "2054-12-05");
        borrow(copyOf(hobbit, libraryA), "returned", "2054-12-02", "2054-12-06");
        borrow(copyOf(hobbit, libraryB), "returned", "2054-12-03", "2054-12-07");
        borrow(copyOf(sapiens, libraryB), "returned", "2054-12-04", "2054-12-08");

        JsonNode inB = bookStatistics("month", libraryB);
        assertThat(bookIds(inB.get("mostBorrowed"))).containsExactly(sapiens, hobbit);
        assertThat(loansOf(inB.get("mostBorrowed"), sapiens)).isEqualTo(1);
        assertThat(loansOf(inB.get("mostBorrowed"), hobbit)).isEqualTo(1);
        assertThat(bookIds(inB.get("leastBorrowed"))).containsExactlyInAnyOrder(sapiens, hobbit);

        JsonNode everywhere = bookStatistics("month", null);
        assertThat(loansOf(everywhere.get("mostBorrowed"), hobbit)).isEqualTo(3);
    }

    @Test
    @DisplayName("US-03: the statistics are refused to a student")
    void refusesTheStatisticsToAStudent() throws Exception {
        mockMvc.perform(get(BOOK_STATISTICS).with(user("student@booksnap.net").roles("USER")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("an unknown period is a bad request")
    void unknownPeriodIsABadRequest() throws Exception {
        mockMvc.perform(get(BOOK_STATISTICS).param("period", "year")
                        .with(user("librarian@booksnap.net").roles("LIBRARIAN")))
                .andExpect(status().isBadRequest());
    }

    private void today(String day) {
        when(clock.instant()).thenReturn(LocalDate.parse(day).atStartOfDay(ZoneOffset.UTC).toInstant());
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
    }

    private long createLibrary() {
        return jdbcTemplate.queryForObject(
                "INSERT INTO library (name) VALUES (?) RETURNING id", Long.class,
                "Dashboard " + UUID.randomUUID().toString().substring(0, 8));
    }

    private long createBook(String title) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO book (title, is_fiction) VALUES (?, true) RETURNING id", Long.class,
                title + " " + suffix);
    }

    private long copyOf(long bookId, long libraryId) {
        return copyOf(bookId, libraryId, "available");
    }

    private long copyOf(long bookId, long libraryId, String status) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO copy (book_id, section_name, identification_code, library_id, status) "
                        + "VALUES (?, 'Fiction', ?, ?, ?::copy_status) RETURNING id",
                Long.class, bookId, "DSH-" + UUID.randomUUID().toString().substring(0, 8), libraryId, status);
    }

    private void borrow(long copyId, String status, String startDate, String endDate) {
        jdbcTemplate.update(
                "INSERT INTO borrowing (copy_id, user_id, status, start_date, end_date) "
                        + "VALUES (?, ?, ?::borrowing_status, ?::date, ?::date)",
                copyId, student(), status, startDate, endDate);
    }

    private long student() {
        if (studentId == null) {
            studentId = jdbcTemplate.queryForObject(
                    "INSERT INTO users (first_name, last_name, email) VALUES ('Stat', 'Reader', ?) RETURNING id",
                    Long.class, "statistics-" + suffix + "@example.com");
        }
        return studentId;
    }

    private JsonNode bookStatistics(String period, Long libraryId) throws Exception {
        var request = get(BOOK_STATISTICS).param("period", period)
                .with(user("librarian@booksnap.net").roles("LIBRARIAN"));
        if (libraryId != null) {
            request.param("libraryId", libraryId.toString());
        }
        String body = mockMvc.perform(request)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return new ObjectMapper().readTree(body);
    }

    private static List<Long> bookIds(JsonNode books) {
        List<Long> ids = new ArrayList<>();
        books.forEach(book -> ids.add(book.get("bookId").asLong()));
        return ids;
    }

    private static long loansOf(JsonNode books, long bookId) {
        for (JsonNode book : books) {
            if (book.get("bookId").asLong() == bookId) {
                return book.get("loans").asLong();
            }
        }
        throw new AssertionError("book " + bookId + " is not in " + books);
    }
}
