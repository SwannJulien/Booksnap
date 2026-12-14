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
    private static final String READER_STATISTICS = "/api/v1/dashboard/reader-statistics";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private Clock clock;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);

    private Long studentId;

    @Test
    @DisplayName("feat-11: the dashboard data is refused to a student")
    void refusesTheCountersToAStudent() throws Exception {
        mockMvc.perform(get(COUNTERS).with(user("student@booksnap.net").roles("USER")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("feat-11: the dashboard data is refused without a session")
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
    @DisplayName("feat-11: a loan counts in the period it started")
    void aLoanCountsInThePeriodItStarted() throws Exception {
        today("2026-12-13");
        long library = createLibrary();
        long sapiens = createBook("Sapiens");
        borrow(copyOf(sapiens, library), "returned", "2026-11-28", "2026-12-05");

        JsonNode statistics = bookStatistics("month", library);

        assertThat(statistics.get("mostBorrowed")).isEmpty();
    }

    @Test
    @DisplayName("feat-11: returned, overdue and lost loans count")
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
    @DisplayName("feat-11: with the same number of loans, the most borrowed books are sorted by title")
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
    @DisplayName("feat-11: \"Most borrowed\" stops at 10 books")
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
    @DisplayName("feat-11: changing the period recomputes the rankings")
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
    @DisplayName("feat-11: each period has its bounds")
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
    @DisplayName("feat-11: early in the calendar year, the school year starts in September of the previous year")
    void earlyInTheCalendarYearTheSchoolYearStartsTheSeptemberBefore() throws Exception {
        today("2027-02-10");
        long library = createLibrary();
        long sapiens = createBook("Sapiens");
        borrow(copyOf(sapiens, library), "returned", "2026-10-05", "2026-10-19");

        JsonNode statistics = bookStatistics("school_year", library);

        assertThat(loansOf(statistics.get("mostBorrowed"), sapiens)).isEqualTo(1);
    }

    @Test
    @DisplayName("feat-11: the week starts on Monday")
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
    @DisplayName("feat-11: a book with no owned copy in the library is not among the least borrowed")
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
    @DisplayName("feat-11: the loans of a deleted copy count for its book")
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
    @DisplayName("feat-11: a deleted book appears in neither list")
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
    @DisplayName("feat-11: the library choice filters both lists")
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
    @DisplayName("feat-11: the statistics are refused to a student")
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

    @Test
    @DisplayName("feat-11: with the same number of loans, top readers are sorted by name")
    void sameNumberOfLoansSortsTopReadersByName() throws Exception {
        today("2026-12-13");
        long library = createLibrary();
        long copy = copyOf(createBook("Sapiens"), library);
        long isla = student("Isla", "Thomas", "ks_1", "Goya");
        long henry = student("Henry", "Anderson", "ks_3", "Dali");
        loans(isla, copy, 2, "2026-12-02");
        loans(henry, copy, 2, "2026-12-03");

        JsonNode statistics = readerStatistics("month", library);

        assertThat(userIds(statistics.get("topReaders"))).containsExactly(henry, isla);
    }

    @Test
    @DisplayName("feat-11: \"Top readers\" stops at 10 students")
    void topReadersStopsAtTenStudents() throws Exception {
        today("2026-12-13");
        long library = createLibrary();
        long copy = copyOf(createBook("Sapiens"), library);
        IntStream.rangeClosed(1, 12).forEach(number ->
                loans(student("Reader", "Number %02d".formatted(number), null, null), copy, 1, "2026-12-02"));

        JsonNode statistics = readerStatistics("month", library);

        assertThat(statistics.get("topReaders")).hasSize(10);
    }

    @Test
    @DisplayName("feat-11: staff are counted neither among the readers nor in the houses")
    void staffAreCountedNeitherAmongReadersNorInHouses() throws Exception {
        today("2054-12-13");
        onlyTestStudentsAreActive();
        School school = defaultStudents();
        long copy = copyOf(createBook("Sapiens"), createLibrary());
        long bob = staff("Bob", "Johnson", "ks_3", "Velazquez");
        loans(bob, copy, 6, "2054-12-02");
        loans(school.frank(), copy, 1, "2054-12-03");

        String body = mockMvc.perform(get(READER_STATISTICS).param("period", "month")
                        .with(user("admin@booksnap.net").roles("ADMIN")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode statistics = new ObjectMapper().readTree(body);

        assertThat(userIds(statistics.get("topReaders"))).doesNotContain(bob);
        JsonNode velazquez = house(statistics, "Velazquez");
        assertThat(velazquez.get("loans").asLong()).isEqualTo(1);
        assertThat(velazquez.get("students").asLong()).isEqualTo(1);
        assertThat(keyStage(statistics, "ks_3").get("loans").asLong()).isZero();
    }

    @Test
    @DisplayName("feat-11: a deactivated student stays in the rankings but not in the headcount")
    void aDeactivatedStudentStaysInTheRankingsButNotInTheHeadcount() throws Exception {
        today("2054-12-13");
        onlyTestStudentsAreActive();
        School school = defaultStudents();
        long copy = copyOf(createBook("Sapiens"), createLibrary());
        loans(school.isla(), copy, 4, "2054-12-02");
        deactivate(school.isla());
        loans(school.emma(), copy, 2, "2054-12-03");

        JsonNode statistics = readerStatistics("month", null);

        assertThat(loansOfReader(statistics.get("topReaders"), school.isla())).isEqualTo(4);
        JsonNode goya = house(statistics, "Goya");
        assertThat(goya.get("loans").asLong()).isEqualTo(6);
        assertThat(goya.get("students").asLong()).isEqualTo(1);
    }

    @Test
    @DisplayName("feat-11: houses are ranked by loans per student")
    void housesAreRankedByLoansPerStudent() throws Exception {
        today("2054-12-13");
        onlyTestStudentsAreActive();
        School school = defaultStudents();
        long copy = copyOf(createBook("Sapiens"), createLibrary());
        loans(school.clara(), copy, 2, "2054-12-02");
        loans(school.grace(), copy, 2, "2054-12-02");
        loans(school.daniel(), copy, 5, "2054-12-02");
        loans(school.emma(), copy, 1, "2054-12-02");
        loans(school.isla(), copy, 1, "2054-12-02");
        loans(school.frank(), copy, 3, "2054-12-02");

        JsonNode houses = readerStatistics("month", null).get("houses");

        assertThat(houseRows(houses)).containsExactly(
                "Velazquez 3 1", "Dali 5 2", "Picasso 4 2", "Goya 2 2");
    }

    @Test
    @DisplayName("feat-11: with the same loans per student, the house with the larger total comes first")
    void sameLoansPerStudentPutsTheLargerTotalFirst() throws Exception {
        today("2054-12-13");
        onlyTestStudentsAreActive();
        School school = defaultStudents();
        long copy = copyOf(createBook("Sapiens"), createLibrary());
        loans(school.daniel(), copy, 2, "2054-12-02");
        loans(school.henry(), copy, 2, "2054-12-02");
        loans(school.frank(), copy, 2, "2054-12-02");

        JsonNode houses = readerStatistics("month", null).get("houses");

        assertThat(houseNames(houses)).containsSubsequence("Dali", "Velazquez");
    }

    @Test
    @DisplayName("feat-11: a house with no loans in the period is listed at zero")
    void aHouseWithNoLoansIsListedAtZero() throws Exception {
        today("2054-12-13");
        onlyTestStudentsAreActive();
        School school = defaultStudents();
        loans(school.clara(), copyOf(createBook("Sapiens"), createLibrary()), 1, "2054-12-02");

        JsonNode goya = house(readerStatistics("month", null), "Goya");

        assertThat(goya.get("loans").asLong()).isZero();
        assertThat(goya.get("students").asLong()).isEqualTo(2);
    }

    @Test
    @DisplayName("feat-11: houses written with a different case are a single house")
    void housesWrittenWithADifferentCaseAreASingleHouse() throws Exception {
        today("2054-12-13");
        onlyTestStudentsAreActive();
        School school = defaultStudents();
        long leo = student("Leo", "Martin", null, "velazquez");
        long copy = copyOf(createBook("Sapiens"), createLibrary());
        loans(school.frank(), copy, 1, "2054-12-02");
        loans(leo, copy, 1, "2054-12-03");

        JsonNode houses = readerStatistics("month", null).get("houses");

        List<JsonNode> velazquez = new ArrayList<>();
        houses.forEach(row -> {
            if (row.get("house").asText().equalsIgnoreCase("Velazquez")) {
                velazquez.add(row);
            }
        });
        assertThat(velazquez).hasSize(1);
        assertThat(velazquez.get(0).get("loans").asLong()).isEqualTo(2);
        assertThat(velazquez.get(0).get("students").asLong()).isEqualTo(2);
    }

    @Test
    @DisplayName("feat-11: a house whose students are all deactivated is not listed")
    void aHouseWhoseStudentsAreAllDeactivatedIsNotListed() throws Exception {
        today("2054-12-13");
        onlyTestStudentsAreActive();
        School school = defaultStudents();
        loans(school.frank(), copyOf(createBook("Sapiens"), createLibrary()), 2, "2054-12-02");
        deactivate(school.frank());

        JsonNode statistics = readerStatistics("month", null);

        assertThat(houseNames(statistics.get("houses"))).doesNotContain("Velazquez");
        assertThat(loansOfReader(statistics.get("topReaders"), school.frank())).isEqualTo(2);
    }

    @Test
    @DisplayName("feat-11: key stages follow the same rule as houses")
    void keyStagesFollowTheSameRuleAsHouses() throws Exception {
        today("2054-12-13");
        onlyTestStudentsAreActive();
        School school = defaultStudents();
        long copy = copyOf(createBook("Sapiens"), createLibrary());
        loans(school.clara(), copy, 1, "2054-12-02");
        loans(school.isla(), copy, 1, "2054-12-02");
        loans(school.daniel(), copy, 4, "2054-12-02");

        JsonNode keyStages = readerStatistics("month", null).get("keyStages");

        List<String> rows = keyStageRows(keyStages);
        assertThat(rows).hasSize(6);
        assertThat(rows.subList(0, 2)).containsExactly("ks_4 4 1", "ks_1 2 2");
        assertThat(keyStageNames(keyStages).subList(2, 6))
                .containsExactlyInAnyOrder("pre_school", "ks_2", "ks_3", "ks_5");
        for (int index = 2; index < 6; index++) {
            assertThat(keyStages.get(index).get("loans").asLong()).isZero();
        }
    }

    @Test
    @DisplayName("feat-11: with the same loans per student and total, key stages follow school order")
    void sameLoansPerStudentAndTotalFollowSchoolOrder() throws Exception {
        today("2054-12-13");
        onlyTestStudentsAreActive();
        for (String stage : List.of("ks_5", "ks_3", "ks_1", "pre_school", "ks_4", "ks_2")) {
            student("Stage", stage, stage, null);
        }

        JsonNode keyStages = readerStatistics("month", null).get("keyStages");

        assertThat(keyStageNames(keyStages))
                .containsExactly("pre_school", "ks_1", "ks_2", "ks_3", "ks_4", "ks_5");
    }

    @Test
    @DisplayName("feat-11: in one library, loans are filtered but the headcount stays the whole school's")
    void inOneLibraryLoansAreFilteredButTheHeadcountIsTheSchools() throws Exception {
        today("2054-12-13");
        onlyTestStudentsAreActive();
        School school = defaultStudents();
        long libraryA = createLibrary();
        long libraryB = createLibrary();
        long sapiens = createBook("Sapiens");
        loans(school.daniel(), copyOf(sapiens, libraryA), 2, "2054-12-02");
        loans(school.daniel(), copyOf(sapiens, libraryB), 1, "2054-12-03");

        JsonNode statistics = readerStatistics("month", libraryB);

        assertThat(userIds(statistics.get("topReaders"))).containsExactly(school.daniel());
        assertThat(loansOfReader(statistics.get("topReaders"), school.daniel())).isEqualTo(1);
        JsonNode dali = house(statistics, "Dali");
        assertThat(dali.get("loans").asLong()).isEqualTo(1);
        assertThat(dali.get("students").asLong()).isEqualTo(2);
    }

    @Test
    @DisplayName("feat-11: the loans of a deleted book still count for their reader")
    void theLoansOfADeletedBookStillCountForTheirReader() throws Exception {
        today("2054-12-13");
        onlyTestStudentsAreActive();
        School school = defaultStudents();
        long library = createLibrary();
        long sapiens = createBook("Sapiens");
        long sapiensCopy = copyOf(sapiens, library);
        loans(school.clara(), sapiensCopy, 2, "2054-12-02");
        loans(school.clara(), copyOf(createBook("The Hobbit"), library), 1, "2054-12-03");
        jdbcTemplate.update("UPDATE book SET deleted_at = now() WHERE id = ?", sapiens);
        jdbcTemplate.update("UPDATE copy SET deleted_at = now() WHERE id = ?", sapiensCopy);

        JsonNode statistics = readerStatistics("month", null);

        assertThat(loansOfReader(statistics.get("topReaders"), school.clara())).isEqualTo(3);
        assertThat(house(statistics, "Picasso").get("loans").asLong()).isEqualTo(3);
        assertThat(keyStage(statistics, "ks_1").get("loans").asLong()).isEqualTo(3);
    }

    @Test
    @DisplayName("feat-11: changing the period recomputes the three rankings")
    void changingThePeriodRecomputesTheThreeRankings() throws Exception {
        today("2054-12-13");
        onlyTestStudentsAreActive();
        School school = defaultStudents();
        long copy = copyOf(createBook("Sapiens"), createLibrary());
        loans(school.clara(), copy, 1, "2054-12-08");
        loans(school.daniel(), copy, 1, "2054-12-02");

        JsonNode statistics = readerStatistics("week", null);

        assertThat(userIds(statistics.get("topReaders"))).containsExactly(school.clara());
        assertThat(house(statistics, "Dali").get("loans").asLong()).isZero();
    }

    @Test
    @DisplayName("feat-11: with no active student in a house, the section says so")
    void withNoActiveStudentInAHouseTheSectionSaysSo() throws Exception {
        today("2054-12-13");
        onlyTestStudentsAreActive();
        student("Leo", "Martin", null, null);

        JsonNode statistics = readerStatistics("month", null);

        assertThat(statistics.get("houses")).isEmpty();
        assertThat(statistics.get("keyStages")).isEmpty();
    }

    @Test
    @DisplayName("feat-11: the reader rankings are refused to a student")
    void refusesTheReaderRankingsToAStudent() throws Exception {
        mockMvc.perform(get(READER_STATISTICS).with(user("student@booksnap.net").roles("USER")))
                .andExpect(status().isForbidden());
    }

    private record School(long clara, long daniel, long emma, long frank, long grace, long henry, long isla) {
    }

    private School defaultStudents() {
        return new School(
                student("Clara", "Dupont", "ks_1", "Picasso"),
                student("Daniel", "Smith", "ks_4", "Dali"),
                student("Emma", "Wilson", "pre_school", "Goya"),
                student("Frank", "Brown", "ks_2", "Velazquez"),
                student("Grace", "Taylor", "ks_5", "Picasso"),
                student("Henry", "Anderson", "ks_3", "Dali"),
                student("Isla", "Thomas", "ks_1", "Goya"));
    }

    private long student(String firstName, String lastName, String keyStage, String house) {
        return createUser(firstName, lastName, keyStage, house, "user");
    }

    private long staff(String firstName, String lastName, String keyStage, String house) {
        return createUser(firstName, lastName, keyStage, house, "librarian");
    }

    private long createUser(String firstName, String lastName, String keyStage, String house, String role) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (first_name, last_name, email, key_stage, house, role) "
                        + "VALUES (?, ?, ?, ?::key_stage, ?, ?::user_role) RETURNING id",
                Long.class, firstName, lastName,
                "reader-" + suffix + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com",
                keyStage, house, role);
    }

    private void deactivate(long userId) {
        jdbcTemplate.update("UPDATE users SET is_active = false WHERE id = ?", userId);
    }

    /** The development database has active students in the same houses and key stages. */
    private void onlyTestStudentsAreActive() {
        jdbcTemplate.update("UPDATE users SET is_active = false WHERE role = 'user'");
    }

    private void loans(long userId, long copyId, int count, String startDate) {
        for (int loan = 0; loan < count; loan++) {
            jdbcTemplate.update(
                    "INSERT INTO borrowing (copy_id, user_id, status, start_date, end_date) "
                            + "VALUES (?, ?, 'returned', ?::date, ?::date)",
                    copyId, userId, startDate, startDate);
        }
    }

    private JsonNode readerStatistics(String period, Long libraryId) throws Exception {
        var request = get(READER_STATISTICS).param("period", period)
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

    private static List<Long> userIds(JsonNode readers) {
        List<Long> ids = new ArrayList<>();
        readers.forEach(reader -> ids.add(reader.get("userId").asLong()));
        return ids;
    }

    private static long loansOfReader(JsonNode readers, long userId) {
        for (JsonNode reader : readers) {
            if (reader.get("userId").asLong() == userId) {
                return reader.get("loans").asLong();
            }
        }
        throw new AssertionError("reader " + userId + " is not in " + readers);
    }

    private static List<String> houseNames(JsonNode houses) {
        List<String> names = new ArrayList<>();
        houses.forEach(row -> names.add(row.get("house").asText()));
        return names;
    }

    private static List<String> houseRows(JsonNode houses) {
        List<String> rows = new ArrayList<>();
        houses.forEach(row -> rows.add(
                row.get("house").asText() + " " + row.get("loans").asLong() + " " + row.get("students").asLong()));
        return rows;
    }

    private static List<String> keyStageNames(JsonNode keyStages) {
        List<String> names = new ArrayList<>();
        keyStages.forEach(row -> names.add(row.get("keyStage").asText()));
        return names;
    }

    private static List<String> keyStageRows(JsonNode keyStages) {
        List<String> rows = new ArrayList<>();
        keyStages.forEach(row -> rows.add(
                row.get("keyStage").asText() + " " + row.get("loans").asLong() + " " + row.get("students").asLong()));
        return rows;
    }

    private static JsonNode house(JsonNode statistics, String name) {
        return rowWhere(statistics.get("houses"), "house", name);
    }

    private static JsonNode keyStage(JsonNode statistics, String name) {
        return rowWhere(statistics.get("keyStages"), "keyStage", name);
    }

    private static JsonNode rowWhere(JsonNode rows, String field, String value) {
        for (JsonNode row : rows) {
            if (row.get(field).asText().equals(value)) {
                return row;
            }
        }
        throw new AssertionError(field + " " + value + " is not in " + rows);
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
