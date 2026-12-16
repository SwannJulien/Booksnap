package net.booksnap.demo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <p><strong>Needs the database container up</strong> ({@code docker compose up -d db}), but
 * never touches the development database: the context runs on the throwaway database
 * {@code booksnap_demo_test}, recreated empty before the context starts so that Flyway builds
 * its schema, and the reset command runs against that database only.
 *
 * <p>Not {@code @Transactional}: the reset command commits from its own psql session.
 * Every test that resets again ends by resetting on {@link #DAY}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DemoDatasetTest {

    private static final String DATABASE = "booksnap_demo_test";
    // The first of a month: "This month" then holds the loading day only.
    private static final LocalDate DAY = LocalDate.of(2054, 3, 1);
    private static final String ADMIN = "admin@example.com";
    private static final String LIBRARIAN = "librarian@example.com";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private Clock clock;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @DynamicPropertySource
    static void onAThrowawayDatabase(DynamicPropertyRegistry registry) {
        runScript(Map.of(), "scripts/recreate-e2e-db.sh", "--database", DATABASE);
        registry.add("POSTGRES_DB", () -> DATABASE);
        // Otherwise the bootstrap read from server/.env creates an administrator in the database.
        registry.add("booksnap.bootstrap.admin.email", () -> "");
    }

    @BeforeAll
    void resetOnTheLoadingDay() {
        reset(DAY);
    }

    @BeforeEach
    void today() {
        ZoneId zone = ZoneId.systemDefault();
        when(clock.instant()).thenReturn(DAY.atTime(12, 0).atZone(zone).toInstant());
        when(clock.getZone()).thenReturn(zone);
    }

    @Test
    @DisplayName("feat-12: the reset loads the demo dataset and keeps the schema")
    void theResetLoadsTheDemoDatasetAndKeepsTheSchema() {
        String marker = "Before reset " + UUID.randomUUID().toString().substring(0, 8);
        Map<String, Object> preschoolRules = jdbcTemplate.queryForMap(
                "SELECT borrowing_duration_days, pickup_window_days FROM library WHERE name = 'Preschool'");
        jdbcTemplate.update("INSERT INTO library (name) VALUES (?)", marker);
        jdbcTemplate.update(
                "INSERT INTO users (first_name, last_name, email) VALUES ('Before', 'Reset', ?)",
                marker.replace(' ', '-').toLowerCase() + "@example.com");
        jdbcTemplate.update("INSERT INTO book (title, is_fiction) VALUES (?, true)", marker);
        jdbcTemplate.update(
                "UPDATE library SET borrowing_duration_days = 99, pickup_window_days = 99 WHERE name = 'Preschool'");
        List<Map<String, Object>> flywayHistory = flywayHistory();

        reset(DAY);

        assertThat(count("SELECT count(*) FROM library WHERE name = ?", marker)).isZero();
        assertThat(count("SELECT count(*) FROM users WHERE first_name = 'Before' AND last_name = 'Reset'")).isZero();
        assertThat(count("SELECT count(*) FROM book WHERE title = ?", marker)).isZero();
        assertThat(jdbcTemplate.queryForMap(
                "SELECT borrowing_duration_days, pickup_window_days FROM library WHERE name = 'Preschool'"))
                .isEqualTo(preschoolRules);
        assertThat(count("SELECT count(*) FROM users WHERE email = ?", ADMIN)).isEqualTo(1);
        assertThat(flywayHistory()).isEqualTo(flywayHistory);
        assertThat(count("SELECT count(*) FROM dewey_category")).isPositive();
    }

    @Test
    @DisplayName("feat-12: the demo dataset holds two libraries that each have copies")
    void twoLibrariesThatEachHaveCopies() {
        for (String library : List.of("Preschool", "Primary")) {
            assertThat(count("SELECT count(*) FROM library WHERE name = ?", library))
                    .as(library).isEqualTo(1);
            assertThat(count("SELECT count(*) FROM copy c JOIN library l ON l.id = c.library_id "
                    + "WHERE l.name = ? AND c.deleted_at IS NULL", library))
                    .as(library).isGreaterThanOrEqualTo(10);
        }
    }

    @Test
    @DisplayName("feat-12: the demo dataset holds at least 25 books that all have a cover")
    void atLeast25BooksThatAllHaveACover() {
        assertThat(count("SELECT count(*) FROM book WHERE deleted_at IS NULL")).isGreaterThanOrEqualTo(25);
        assertThat(count("SELECT count(*) FROM book WHERE deleted_at IS NULL AND is_fiction")).isPositive();
        assertThat(count("SELECT count(*) FROM book WHERE deleted_at IS NULL AND NOT is_fiction")).isPositive();
        assertThat(jdbcTemplate.queryForList(
                "SELECT b.title FROM book b WHERE b.deleted_at IS NULL AND NOT EXISTS ("
                        + "SELECT 1 FROM cover c WHERE c.isbn = COALESCE(NULLIF(b.isbn13, ''), NULLIF(b.isbn10, '')))",
                String.class))
                .as("books without a cover").isEmpty();
    }

    @Test
    @DisplayName("feat-12: the demo dataset spreads the students over the four houses and every key stage")
    void studentsSpreadOverTheFourHousesAndEveryKeyStage() {
        String activeStudent = "role = 'user' AND is_active = true";
        assertThat(count("SELECT count(*) FROM users WHERE " + activeStudent)).isGreaterThanOrEqualTo(35);
        for (String house : List.of("Goya", "Velazquez", "Picasso", "Dali")) {
            assertThat(count("SELECT count(*) FROM users WHERE " + activeStudent + " AND house = ?", house))
                    .as(house).isPositive();
        }
        for (String keyStage : List.of("pre_school", "ks_1", "ks_2", "ks_3", "ks_4", "ks_5")) {
            assertThat(count("SELECT count(*) FROM users WHERE " + activeStudent + " AND key_stage::text = ?", keyStage))
                    .as(keyStage).isPositive();
        }
        assertThat(count("SELECT count(*) FROM users WHERE role = 'user' AND is_active IS NOT TRUE"))
                .isGreaterThanOrEqualTo(2);
    }

    @Test
    @DisplayName("feat-12: the demo dataset creates the two demo accounts and two other librarians")
    void theTwoDemoAccountsAndTwoOtherLibrarians() throws Exception {
        JsonNode admin = login(ADMIN, "booksnap-admin");
        assertThat(admin.get("firstName").asText() + " " + admin.get("lastName").asText())
                .isEqualTo("Demo Administrator");
        assertThat(admin.get("role").asText()).isEqualTo("admin");
        assertThat(isActive(ADMIN)).isTrue();

        JsonNode librarian = login(LIBRARIAN, "booksnap-librarian");
        assertThat(librarian.get("firstName").asText() + " " + librarian.get("lastName").asText())
                .isEqualTo("Demo Librarian");
        assertThat(librarian.get("role").asText()).isEqualTo("librarian");
        assertThat(isActive(LIBRARIAN)).isTrue();

        assertThat(count("SELECT count(*) FROM users WHERE role = 'librarian' AND is_active = true AND email <> ?",
                LIBRARIAN)).isGreaterThanOrEqualTo(2);
    }

    @Test
    @DisplayName("feat-12: the demo dataset holds loans on time, due today and due tomorrow")
    void loansOnTimeDueTodayAndDueTomorrow() {
        String inProgress = "SELECT count(*) FROM borrowing WHERE status = 'borrowed' AND ";
        assertThat(count(inProgress + "end_date = ?", DAY)).isPositive();
        assertThat(count(inProgress + "end_date = ?", DAY.plusDays(1))).isPositive();
        assertThat(count(inProgress + "end_date > ?", DAY.plusDays(1))).isGreaterThanOrEqualTo(5);
        assertThat(count("SELECT count(*) FROM borrowing WHERE status = 'overdue' AND end_date >= ?", DAY)).isZero();
    }

    @Test
    @DisplayName("feat-12: the demo dataset holds overdue loans in every library")
    void overdueLoansInEveryLibrary() {
        assertThat(count("SELECT count(*) FROM borrowing WHERE status = 'overdue'")).isGreaterThanOrEqualTo(4);
        assertThat(count("SELECT count(*) FROM borrowing WHERE status = 'overdue' AND end_date < ? AND end_date >= ?",
                DAY, DAY.minusDays(2))).as("overdue since J-2 or later").isPositive();
        assertThat(count("SELECT count(*) FROM borrowing WHERE status = 'overdue' AND end_date <= ?",
                DAY.minusDays(30))).as("overdue since J-30 or earlier").isPositive();
        assertThat(jdbcTemplate.queryForList(
                "SELECT l.name FROM library l WHERE NOT EXISTS ("
                        + "SELECT 1 FROM borrowing b JOIN copy c ON c.id = b.copy_id "
                        + "WHERE b.status = 'overdue' AND c.library_id = l.id)",
                String.class))
                .as("libraries without an overdue loan").isEmpty();
        // The context, and its startup schedulers, ran before the reset: no scheduler marked these.
        assertThat(count("SELECT count(*) FROM borrowing WHERE status = 'borrowed' AND end_date < ?", DAY))
                .as("past-due loans not marked overdue").isZero();
    }

    @Test
    @DisplayName("feat-12: the demo dataset holds a queue of holds on one book")
    void aQueueOfHoldsOnOneBook() {
        assertThat(count("SELECT count(*) FROM (SELECT book_id, library_id FROM hold WHERE status = 'pending' "
                + "GROUP BY book_id, library_id HAVING count(DISTINCT user_id) >= 2) queues"))
                .isPositive();
    }

    @Test
    @DisplayName("feat-12: the demo dataset holds holds to collect whose pickup window ends today and tomorrow")
    void holdsToCollectEndingTodayAndTomorrow() {
        for (LocalDate end : List.of(DAY, DAY.plusDays(1))) {
            List<String> copyStatuses = jdbcTemplate.queryForList(
                    "SELECT c.status::text FROM hold h JOIN copy c ON c.id = h.copy_id "
                            + "WHERE h.status = 'active' AND h.end_date = ?",
                    String.class, end);
            assertThat(copyStatuses).as("holds to collect ending " + end).isNotEmpty();
            assertThat(copyStatuses).as("copies set aside for holds ending " + end).containsOnly("on_hold");
        }
    }

    @Test
    @DisplayName("feat-12: the demo dataset holds fulfilled, expired and cancelled holds")
    void fulfilledExpiredAndCancelledHolds() {
        for (String status : List.of("fulfilled", "expired", "cancelled")) {
            assertThat(count("SELECT count(*) FROM hold WHERE status::text = ?", status)).as(status).isPositive();
        }
    }

    @Test
    @DisplayName("feat-12: the demo dataset holds a damaged copy, a lost copy and a lost loan")
    void aDamagedCopyALostCopyAndALostLoan() {
        assertThat(count("SELECT count(*) FROM copy WHERE deleted_at IS NULL AND status = 'damaged'")).isPositive();
        assertThat(count("SELECT count(*) FROM copy WHERE deleted_at IS NULL AND status = 'lost'")).isPositive();
        assertThat(count("SELECT count(*) FROM borrowing WHERE status = 'lost'")).isPositive();
    }

    @Test
    @DisplayName("feat-12: the demo dataset fills the archive with a deleted book and a deleted copy")
    void theArchiveHoldsADeletedBookAndADeletedCopy() throws Exception {
        assertThat(read("/api/v1/archive/books").get("data")).isNotEmpty();

        List<Long> bookIdsOfDeletedCopies = new ArrayList<>();
        read("/api/v1/archive/copies?size=100").get("data")
                .forEach(copy -> bookIdsOfDeletedCopies.add(copy.get("bookId").asLong()));
        assertThat(bookIdsOfDeletedCopies)
                .as("a deleted copy whose book is not deleted")
                .anyMatch(bookId -> count("SELECT count(*) FROM book WHERE id = ? AND deleted_at IS NULL", bookId) == 1);
    }

    @Test
    @DisplayName("feat-12: the demo dataset holds returned loans in each of the last twelve months")
    void returnedLoansInEachOfTheLastTwelveMonths() {
        YearMonth month = YearMonth.from(DAY);
        for (int i = 1; i <= 12; i++) {
            YearMonth previous = month.minusMonths(i);
            assertThat(count("SELECT count(*) FROM borrowing WHERE status = 'returned' AND start_date BETWEEN ? AND ?",
                    previous.atDay(1), previous.atEndOfMonth()))
                    .as("returned loans started in " + previous).isGreaterThanOrEqualTo(3);
        }
        assertThat(count("SELECT count(*) FROM borrowing WHERE start_date = ?", DAY)).isPositive();
    }

    @Test
    @DisplayName("feat-12: the history of a past loan is dated from the loan, not from the loading")
    void theHistoryOfAPastLoanIsDatedFromTheLoan() throws Exception {
        Map<String, Object> loan = jdbcTemplate.queryForMap(
                "SELECT copy_id, user_id, start_date, last_modified_date::date AS returned_on FROM borrowing "
                        + "WHERE status = 'returned' AND start_date < ? ORDER BY start_date, id LIMIT 1",
                DAY.minusDays(30));
        long copyId = ((Number) loan.get("copy_id")).longValue();
        long studentId = ((Number) loan.get("user_id")).longValue();
        LocalDate started = ((java.sql.Date) loan.get("start_date")).toLocalDate();
        LocalDate returned = ((java.sql.Date) loan.get("returned_on")).toLocalDate();

        JsonNode history = read("/api/v1/copies/" + copyId + "/history?size=200").get("data");

        assertThat(daysOf(history, "borrowed", studentId, started)).isNotEmpty().containsOnly(started);
        assertThat(daysOf(history, "returned", studentId, started)).isNotEmpty().containsOnly(returned);
    }

    @Test
    @DisplayName("feat-12: two resets one day apart show the same situations shifted by one day")
    void twoResetsOneDayApartShowTheSameSituationsShiftedByOneDay() {
        try {
            reset(DAY);
            Snapshot onTheDay = snapshot(DAY);
            reset(DAY.plusDays(1));
            Snapshot onTheNextDay = snapshot(DAY.plusDays(1));

            assertThat(onTheDay.borrowings()).as("nothing to compare").isNotEmpty();
            assertThat(onTheDay.holds()).as("nothing to compare").isNotEmpty();
            assertThat(onTheNextDay.borrowings()).isEqualTo(onTheDay.borrowings());
            assertThat(onTheNextDay.holds()).isEqualTo(onTheDay.holds());
            assertThat(onTheNextDay.counts()).isEqualTo(onTheDay.counts());
        } finally {
            reset(DAY);
        }
    }

    @Test
    @DisplayName("feat-12: the dashboard of a demo administrator shows overdue loans and statistics")
    void theDashboardOfADemoAdministratorShowsOverdueLoansAndStatistics() throws Exception {
        assertThat(read("/api/v1/dashboard/overdue-loans").get("loans")).isNotEmpty();
        assertThat(read("/api/v1/dashboard/book-statistics?period=month").get("mostBorrowed")).isNotEmpty();
        assertThat(read("/api/v1/dashboard/reader-statistics?period=month").get("topReaders")).isNotEmpty();
    }

    private record Snapshot(List<Map<String, Object>> borrowings, List<Map<String, Object>> holds,
                            Map<String, Object> counts) {}

    private Snapshot snapshot(LocalDate day) {
        return new Snapshot(
                jdbcTemplate.queryForList(
                        "SELECT id, status::text, start_date - ?::date AS start, end_date - ?::date AS due "
                                + "FROM borrowing ORDER BY id", day, day),
                jdbcTemplate.queryForList(
                        "SELECT id, status::text, start_date - ?::date AS start, end_date - ?::date AS due, "
                                + "created_date::date - ?::date AS created FROM hold ORDER BY id", day, day, day),
                jdbcTemplate.queryForMap("SELECT "
                        + "(SELECT count(*) FROM borrowing) AS borrowings, "
                        + "(SELECT count(*) FROM hold) AS holds, "
                        + "(SELECT count(*) FROM copy) AS copies, "
                        + "(SELECT count(*) FROM book) AS books, "
                        + "(SELECT count(*) FROM users WHERE role = 'user') AS students"));
    }

    private static List<LocalDate> daysOf(JsonNode history, String type, long studentId, LocalDate started) {
        List<LocalDate> days = new ArrayList<>();
        history.forEach(event -> {
            if (event.get("type").asText().equals(type)
                    && event.path("student").path("id").asLong() == studentId
                    && event.path("detail").path("start_date").asText().equals(started.toString())) {
                days.add(LocalDate.parse(event.get("occurredAt").asText().substring(0, 10)));
            }
        });
        return days;
    }

    private JsonNode login(String email, String password) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    private JsonNode read(String url) throws Exception {
        String body = mockMvc.perform(get(url).with(user(ADMIN).roles("ADMIN")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    private boolean isActive(String email) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT is_active FROM users WHERE email = ?", Boolean.class, email));
    }

    private long count(String sql, Object... args) {
        Long n = jdbcTemplate.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }

    private List<Map<String, Object>> flywayHistory() {
        return jdbcTemplate.queryForList("SELECT * FROM flyway_schema_history ORDER BY installed_rank");
    }

    private static void reset(LocalDate day) {
        runScript(Map.of("BOOKSNAP_DEMO_TODAY", day.toString()),
                "scripts/reset-dev-db.sh", "--database", DATABASE, "--yes");
    }

    // Maven runs the tests from server/, where the scripts' relative paths start.
    private static void runScript(Map<String, String> environment, String... command) {
        List<String> line = new ArrayList<>(List.of("bash"));
        line.addAll(List.of(command));
        ProcessBuilder builder = new ProcessBuilder(line).redirectErrorStream(true);
        builder.environment().putAll(environment);
        try {
            Process process = builder.start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int exitCode = process.waitFor();
            if (exitCode != 0) {
                throw new IllegalStateException(String.join(" ", line) + " exited with " + exitCode + ":\n" + output);
            }
        } catch (IOException e) {
            throw new IllegalStateException("could not run " + String.join(" ", line), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while running " + String.join(" ", line), e);
        }
    }
}
