package net.booksnap.domain.user.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <p><strong>Needs the development database up</strong> ({@code docker compose up -d db}).
 *
 * <p>{@code @Transactional}: {@code lifecycle_event} is append-only, so everything a test
 * writes must be rolled back. MockMvc shares the test's {@code EntityManager}, so
 * {@link #afterWrite()} stands in for the boundary between two real requests.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AccountDeactivationTest {

    private static final String ADMIN = "admin@booksnap.net";
    private static final String LIBRARIAN = "librarian@booksnap.net";
    private static final String STUDENT = "student@booksnap.net";
    private static final long ABSENT_ID = 999999999L;
    private static final String LOANS_IN_PROGRESS = "This account has loans in progress.";
    private static final String DEACTIVATED = "This account is deactivated.";

    private record Book(long bookId, long copyId) {}

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("feat-09: the API refuses to deactivate an account that has a loan in progress (borrowed)")
    void apiRefusesToDeactivateAnAccountWithABorrowedLoan() throws Exception {
        long clara = createStudent();
        borrow(clara, createBook().copyId());
        long hold = insertPendingHoldOnABookThatIsOut(clara);

        expectLoansInProgressRefusal(clara, hold);
    }

    @Test
    @DisplayName("feat-09: the API refuses to deactivate an account that has a loan in progress (overdue)")
    void apiRefusesToDeactivateAnAccountWithAnOverdueLoan() throws Exception {
        long clara = createStudent();
        long loan = borrow(clara, createBook().copyId());
        makeOverdue(loan);
        long hold = insertPendingHoldOnABookThatIsOut(clara);

        expectLoansInProgressRefusal(clara, hold);
    }

    @Test
    @DisplayName("feat-09: a closed loan no longer blocks the deactivation (returned)")
    void returnedLoanNoLongerBlocksTheDeactivation() throws Exception {
        long clara = createStudent();
        long loan = borrow(clara, createBook().copyId());
        json(admin(post("/api/v1/borrowings/" + loan + "/return")), 200);
        afterWrite();

        json(admin(post(deactivate(clara))), 200);

        afterWrite();
        assertThat(isActive(clara)).isFalse();
    }

    @Test
    @DisplayName("feat-09: a closed loan no longer blocks the deactivation (marked as lost)")
    void lostLoanNoLongerBlocksTheDeactivation() throws Exception {
        long clara = createStudent();
        long loan = borrow(clara, createBook().copyId());
        json(admin(post("/api/v1/borrowings/" + loan + "/lost")), 200);
        afterWrite();

        json(admin(post(deactivate(clara))), 200);

        afterWrite();
        assertThat(isActive(clara)).isFalse();
    }

    @Test
    @DisplayName("feat-09: the API refuses a loan or a hold for a deactivated account (loan of an available copy)")
    void apiRefusesALoanForADeactivatedAccount() throws Exception {
        long clara = createStudent();
        Book book = createBook();
        deactivateInSql(clara);

        JsonNode error = json(as(post("/api/v1/borrowings"), LIBRARIAN, "LIBRARIAN")
                .content("{\"userId\": %d, \"copyId\": %d}".formatted(clara, book.copyId())), 409);

        assertThat(error.get("message").asText()).isEqualTo(DEACTIVATED);
        afterWrite();
        assertThat(count("SELECT count(*) FROM borrowing WHERE user_id = ?", clara)).isZero();
    }

    @Test
    @DisplayName("feat-09: the API refuses a loan or a hold for a deactivated account (hold of a book with no free copy)")
    void apiRefusesAHoldForADeactivatedAccount() throws Exception {
        long clara = createStudent();
        Book book = createBook();
        borrow(createStudent(), book.copyId());
        deactivateInSql(clara);

        JsonNode error = json(as(post("/api/v1/holds"), LIBRARIAN, "LIBRARIAN")
                .content("{\"userId\": %d, \"copyId\": %d}".formatted(clara, book.copyId())), 409);

        assertThat(error.get("message").asText()).isEqualTo(DEACTIVATED);
        afterWrite();
        assertThat(count("SELECT count(*) FROM hold WHERE user_id = ?", clara)).isZero();
    }

    @Test
    @DisplayName("feat-09: a pending hold expires on deactivation")
    void pendingHoldExpiresOnDeactivation() throws Exception {
        long clara = createStudent();
        Book book = createBook();
        borrow(createStudent(), book.copyId());
        long claraHold = insertPendingHold(book.bookId(), clara, 3);
        long next = insertPendingHold(book.bookId(), createStudent(), 2);
        insertPendingHold(book.bookId(), createStudent(), 1);
        afterWrite();

        json(admin(post(deactivate(clara))), 200);

        afterWrite();
        assertThat(holdRow(claraHold).get("status")).isEqualTo("expired");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT id FROM hold WHERE book_id = ? AND library_id = ? AND status = 'pending' "
                        + "ORDER BY created_date LIMIT 1",
                Long.class, book.bookId(), preschoolId()))
                .isEqualTo(next);
    }

    @Test
    @DisplayName("feat-09: a copy set aside goes to the next in the queue")
    void copySetAsideGoesToTheNextInTheQueue() throws Exception {
        long clara = createStudent();
        long daniel = createStudent();
        Book book = createBook();
        long claraHold = insertActiveHold(book.bookId(), book.copyId(), clara);
        long danielHold = insertPendingHold(book.bookId(), daniel, 1);
        afterWrite();
        assertThat(copyStatus(book.copyId())).isEqualTo("on_hold");

        json(admin(post(deactivate(clara))), 200);

        afterWrite();
        assertThat(holdRow(claraHold).get("status")).isEqualTo("expired");
        Map<String, Object> danielRow = holdRow(danielHold);
        assertThat(danielRow.get("status")).isEqualTo("active");
        assertThat(((Number) danielRow.get("copy_id")).longValue()).isEqualTo(book.copyId());
        assertThat(copyStatus(book.copyId())).isEqualTo("on_hold");
    }

    @Test
    @DisplayName("feat-09: a copy set aside with nobody next becomes available again")
    void copySetAsideWithNobodyNextBecomesAvailableAgain() throws Exception {
        long clara = createStudent();
        Book book = createBook();
        insertActiveHold(book.bookId(), book.copyId(), clara);
        afterWrite();
        assertThat(copyStatus(book.copyId())).isEqualTo("on_hold");

        json(admin(post(deactivate(clara))), 200);

        afterWrite();
        assertThat(copyStatus(book.copyId())).isEqualTo("available");
    }

    @Test
    @DisplayName("feat-09: holds do not come back on reactivation")
    void holdsDoNotComeBackOnReactivation() throws Exception {
        long clara = createStudent();
        long hold = insertPendingHoldOnABookThatIsOut(clara);
        json(admin(post(deactivate(clara))), 200);
        afterWrite();
        assertThat(holdRow(hold).get("status")).isEqualTo("expired");

        json(admin(post(reactivate(clara))), 200);

        afterWrite();
        assertThat(isActive(clara)).isTrue();
        assertThat(holdRow(hold).get("status")).isEqualTo("expired");
    }

    @Test
    @DisplayName("feat-09: repeating the action changes nothing")
    void repeatingTheActionChangesNothing() throws Exception {
        long clara = createStudent();
        deactivateInSql(clara);

        mockMvc.perform(admin(post(deactivate(clara))))
                .andExpect(status().isOk());

        afterWrite();
        assertThat(isActive(clara)).isFalse();
    }

    @Test
    @DisplayName("feat-09: deactivating an unknown account is not found")
    void unknownAccount() throws Exception {
        JsonNode error = json(admin(post(deactivate(ABSENT_ID))), 404);

        assertThat(error.get("status").asInt()).isEqualTo(404);
        assertThat(error.get("message").asText()).isNotBlank();
    }

    @Test
    @DisplayName("feat-09: only the administrator deactivates or reactivates (LIBRARIAN deactivates)")
    void librarianCannotDeactivate() throws Exception {
        long clara = createStudent();

        mockMvc.perform(as(post(deactivate(clara)), LIBRARIAN, "LIBRARIAN"))
                .andExpect(status().isForbidden());

        afterWrite();
        assertThat(isActive(clara)).isTrue();
    }

    @Test
    @DisplayName("feat-09: only the administrator deactivates or reactivates (LIBRARIAN reactivates)")
    void librarianCannotReactivate() throws Exception {
        long clara = createStudent();
        deactivateInSql(clara);

        mockMvc.perform(as(post(reactivate(clara)), LIBRARIAN, "LIBRARIAN"))
                .andExpect(status().isForbidden());

        afterWrite();
        assertThat(isActive(clara)).isFalse();
    }

    @Test
    @DisplayName("feat-09: only the administrator deactivates or reactivates (USER deactivates)")
    void studentCannotDeactivate() throws Exception {
        long clara = createStudent();

        mockMvc.perform(as(post(deactivate(clara)), STUDENT, "USER"))
                .andExpect(status().isForbidden());

        afterWrite();
        assertThat(isActive(clara)).isTrue();
    }

    private void expectLoansInProgressRefusal(long clara, long hold) throws Exception {
        Map<String, Object> holdBefore = holdRow(hold);

        JsonNode error = json(admin(post(deactivate(clara))), 409);

        assertThat(error.get("message").asText()).isEqualTo(LOANS_IN_PROGRESS);
        afterWrite();
        assertThat(isActive(clara)).isTrue();
        assertThat(holdRow(hold)).isEqualTo(holdBefore);
    }

    private static String deactivate(long userId) {
        return "/api/v1/users/" + userId + "/deactivate";
    }

    private static String reactivate(long userId) {
        return "/api/v1/users/" + userId + "/reactivate";
    }

    private Book createBook() throws Exception {
        String suffix = UUID.randomUUID().toString();
        JsonNode created = json(admin(post("/api/v1/books"))
                .content("""
                        {"title": "US05 deactivate %s", "isFiction": true, "genres": ["US05 Genre %s"],
                         "authors": ["US05 Author %s"], "libraryId": %d, "sectionName": "Fiction"}
                        """.formatted(suffix, suffix, suffix, preschoolId())), 201);
        afterWrite();
        return new Book(created.get("bookId").asLong(), created.get("copyId").asLong());
    }

    private long createStudent() {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (first_name, last_name, email) VALUES (?, ?, ?) RETURNING id",
                Long.class, "Deact" + UUID.randomUUID().toString().substring(0, 8), "Dupont",
                "us05-" + UUID.randomUUID() + "@example.com");
    }

    private void deactivateInSql(long userId) {
        entityManager.flush();
        jdbcTemplate.update("UPDATE users SET is_active = false WHERE id = ?", userId);
        entityManager.clear();
    }

    private long borrow(long userId, long copyId) throws Exception {
        long id = json(admin(post("/api/v1/borrowings"))
                .content("{\"userId\": %d, \"copyId\": %d}".formatted(userId, copyId)), 201)
                .get("id").asLong();
        afterWrite();
        return id;
    }

    private void makeOverdue(long borrowingId) {
        entityManager.flush();
        jdbcTemplate.update("UPDATE borrowing SET status = 'overdue', start_date = current_date - 10, "
                + "end_date = current_date - 3 WHERE id = ?", borrowingId);
        entityManager.clear();
    }

    private long insertPendingHoldOnABookThatIsOut(long userId) throws Exception {
        Book other = createBook();
        borrow(createStudent(), other.copyId());
        long hold = insertPendingHold(other.bookId(), userId, 1);
        afterWrite();
        return hold;
    }

    private long insertPendingHold(long bookId, long userId, int hoursAgo) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO hold (book_id, library_id, user_id, status, created_date) "
                        + "VALUES (?, ?, ?, 'pending', now() - (? * interval '1 hour')) RETURNING id",
                Long.class, bookId, preschoolId(), userId, hoursAgo);
    }

    private long insertActiveHold(long bookId, long copyId, long userId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO hold (book_id, library_id, user_id, copy_id, status, start_date, end_date, created_date) "
                        + "VALUES (?, ?, ?, ?, 'active', current_date, current_date + 7, now() - interval '1 day') "
                        + "RETURNING id",
                Long.class, bookId, preschoolId(), userId, copyId);
    }

    private void afterWrite() {
        entityManager.flush();
        entityManager.clear();
    }

    private Boolean isActive(long userId) {
        return jdbcTemplate.queryForObject("SELECT is_active FROM users WHERE id = ?", Boolean.class, userId);
    }

    private Map<String, Object> holdRow(long holdId) {
        return jdbcTemplate.queryForMap("SELECT status::text AS status, copy_id FROM hold WHERE id = ?", holdId);
    }

    private String copyStatus(long copyId) {
        return jdbcTemplate.queryForObject("SELECT status::text FROM copy WHERE id = ?", String.class, copyId);
    }

    private long count(String sql, long userId) {
        return jdbcTemplate.queryForObject(sql, Long.class, userId);
    }

    private long preschoolId() {
        return jdbcTemplate.queryForObject("SELECT id FROM library WHERE name = 'Preschool'", Long.class);
    }

    private JsonNode json(MockHttpServletRequestBuilder request, int expectedStatus) throws Exception {
        String body = mockMvc.perform(request)
                .andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    private static MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder request) {
        return as(request, ADMIN, "ADMIN");
    }

    private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String username, String role) {
        return request
                .with(user(username).roles(role))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON);
    }
}
