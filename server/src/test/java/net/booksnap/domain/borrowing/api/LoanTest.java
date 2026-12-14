package net.booksnap.domain.borrowing.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import net.booksnap.domain.borrowing.service.OverdueBorrowingScheduler;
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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The lending rules that predate the specs: who may borrow which copy, what a return
 * puts back on the shelf, and when a loan becomes overdue.
 *
 * <p><strong>Needs the development database up</strong> ({@code docker compose up -d db}).
 *
 * <p>{@code @Transactional}: {@code lifecycle_event} is append-only, so everything a test
 * writes must be rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LoanTest {

    private static final String ADMIN = "admin@booksnap.net";

    private record Book(long bookId, long copyId) {}

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private OverdueBorrowingScheduler overdueBorrowingScheduler;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("an available copy is lent: the loan is in progress and the copy goes out")
    void availableCopyIsLent() throws Exception {
        Book book = createBook();

        JsonNode loan = borrow(createStudent(), book.copyId(), 201);

        assertThat(loan.get("status").asText()).isEqualTo("borrowed");
        entityManager.flush();
        assertThat(copyStatus(book.copyId())).isEqualTo("borrowed");
    }

    @Test
    @DisplayName("a damaged copy can still be borrowed")
    void damagedCopyCanBeBorrowed() throws Exception {
        Book book = createBook();
        setCopyStatus(book.copyId(), "damaged");

        borrow(createStudent(), book.copyId(), 201);

        entityManager.flush();
        assertThat(copyStatus(book.copyId())).isEqualTo("borrowed");
    }

    @Test
    @DisplayName("a damaged copy comes back damaged")
    void damagedCopyComesBackDamaged() throws Exception {
        Book book = createBook();
        setCopyStatus(book.copyId(), "damaged");
        long loan = borrow(createStudent(), book.copyId(), 201).get("id").asLong();

        JsonNode returned = giveBack(loan, 200);

        assertThat(returned.get("copyStatus").asText()).isEqualTo("damaged");
        entityManager.flush();
        assertThat(copyStatus(book.copyId())).isEqualTo("damaged");
    }

    @Test
    @DisplayName("a damaged copy that comes back does not serve the queue")
    void damagedCopyDoesNotServeTheQueue() throws Exception {
        Book book = createBook();
        setCopyStatus(book.copyId(), "damaged");
        long loan = borrow(createStudent(), book.copyId(), 201).get("id").asLong();
        entityManager.flush();
        long waiting = insertPendingHold(book.bookId(), createStudent());

        JsonNode returned = giveBack(loan, 200);

        assertThat(returned.get("promotedHoldId") == null || returned.get("promotedHoldId").isNull()).isTrue();
        entityManager.flush();
        assertThat(holdStatus(waiting)).isEqualTo("pending");
        assertThat(copyStatus(book.copyId())).isEqualTo("damaged");
    }

    @Test
    @DisplayName("a copy set aside for a student cannot be borrowed by another")
    void copySetAsideCannotBeBorrowedByAnother() throws Exception {
        Book book = createBook();
        long alice = createStudent();
        long hold = setAsideFor(book, alice);

        borrow(createStudent(), book.copyId(), 409);

        entityManager.flush();
        assertThat(holdStatus(hold)).isEqualTo("active");
        assertThat(copyStatus(book.copyId())).isEqualTo("on_hold");
        assertThat(loansInProgress(book.copyId())).isZero();
    }

    @Test
    @DisplayName("the student a copy is set aside for borrows it, which fulfills the hold")
    void holderBorrowsTheCopySetAside() throws Exception {
        Book book = createBook();
        long alice = createStudent();
        long hold = setAsideFor(book, alice);

        JsonNode loan = borrow(alice, book.copyId(), 201);

        assertThat(loan.get("userId").asLong()).isEqualTo(alice);
        entityManager.flush();
        assertThat(holdStatus(hold)).isEqualTo("fulfilled");
        assertThat(copyStatus(book.copyId())).isEqualTo("borrowed");
    }

    @Test
    @DisplayName("a copy that is out, lost or removed cannot be borrowed")
    void copyOutLostOrRemovedCannotBeBorrowed() throws Exception {
        Book out = createBook();
        borrow(createStudent(), out.copyId(), 201);
        Book lost = createBook();
        setCopyStatus(lost.copyId(), "lost");
        Book removed = createBook();
        setCopyStatus(removed.copyId(), "removed");

        borrow(createStudent(), out.copyId(), 409);
        borrow(createStudent(), lost.copyId(), 409);
        borrow(createStudent(), removed.copyId(), 409);

        entityManager.flush();
        assertThat(loansInProgress(out.copyId())).isEqualTo(1);
        assertThat(loansInProgress(lost.copyId())).isZero();
        assertThat(loansInProgress(removed.copyId())).isZero();
    }

    @Test
    @DisplayName("a deleted copy cannot be borrowed, although its status is still available")
    void deletedCopyCannotBeBorrowed() throws Exception {
        Book book = createBook();
        long extra = addCopy(book);
        mockMvc.perform(admin(delete("/api/v1/copies/" + extra))).andExpect(status().isNoContent());
        entityManager.flush();
        assertThat(copyStatus(extra)).isEqualTo("available");

        borrow(createStudent(), extra, 404);

        entityManager.flush();
        assertThat(loansInProgress(extra)).isZero();
    }

    @Test
    @DisplayName("a returned loan cannot be returned again")
    void returnedLoanCannotBeReturnedAgain() throws Exception {
        Book book = createBook();
        long loan = borrow(createStudent(), book.copyId(), 201).get("id").asLong();
        giveBack(loan, 200);

        JsonNode error = giveBack(loan, 409);

        assertThat(error.get("message").asText()).isEqualTo("This loan is already closed.");
    }

    @Test
    @DisplayName("a loan becomes overdue the day after its due date, not on it")
    void loanBecomesOverdueTheDayAfterItsDueDate() throws Exception {
        long dueYesterday = borrow(createStudent(), createBook().copyId(), 201).get("id").asLong();
        long dueToday = borrow(createStudent(), createBook().copyId(), 201).get("id").asLong();
        entityManager.flush();
        setDueDate(dueYesterday, -1);
        setDueDate(dueToday, 0);

        overdueBorrowingScheduler.markOverdueBorrowings();

        assertThat(loanStatus(dueYesterday)).isEqualTo("overdue");
        assertThat(loanStatus(dueToday)).isEqualTo("borrowed");
    }

    @Test
    @DisplayName("an overdue loan keeps its copy out, and can still be returned")
    void overdueLoanKeepsItsCopyOutAndCanBeReturned() throws Exception {
        Book book = createBook();
        long loan = borrow(createStudent(), book.copyId(), 201).get("id").asLong();
        entityManager.flush();
        setDueDate(loan, -1);
        overdueBorrowingScheduler.markOverdueBorrowings();
        assertThat(copyStatus(book.copyId())).isEqualTo("borrowed");

        JsonNode returned = giveBack(loan, 200);

        assertThat(returned.get("status").asText()).isEqualTo("returned");
        assertThat(returned.get("copyStatus").asText()).isEqualTo("available");
    }

    @Test
    @DisplayName("a staff member borrows like a student")
    void staffMemberBorrowsLikeAStudent() throws Exception {
        Book book = createBook();
        long librarian = createAccount("librarian");

        borrow(librarian, book.copyId(), 201);

        entityManager.flush();
        assertThat(loansInProgress(book.copyId())).isEqualTo(1);
    }

    /** Borrowed, a pending hold placed, then returned: the copy ends up set aside for the student. */
    private long setAsideFor(Book book, long studentId) throws Exception {
        long loan = borrow(createStudent(), book.copyId(), 201).get("id").asLong();
        entityManager.flush();
        long hold = insertPendingHold(book.bookId(), studentId);
        giveBack(loan, 200);
        entityManager.flush();
        assertThat(holdStatus(hold)).isEqualTo("active");
        return hold;
    }

    private Book createBook() throws Exception {
        String suffix = UUID.randomUUID().toString();
        JsonNode created = json(admin(post("/api/v1/books"))
                .content("""
                        {"title": "Loan %s", "isFiction": true, "genres": ["Loan Genre %s"],
                         "authors": ["Loan Author %s"], "libraryId": %d, "sectionName": "Fiction"}
                        """.formatted(suffix, suffix, suffix, preschool())), 201);
        return new Book(created.get("bookId").asLong(), created.get("copyId").asLong());
    }

    private long addCopy(Book book) throws Exception {
        return json(admin(post("/api/v1/copies"))
                .content("""
                        {"bookId": %d, "libraryId": %d, "sectionName": "Fiction", "status": "available"}
                        """.formatted(book.bookId(), preschool())), 201)
                .get("copyId").asLong();
    }

    private JsonNode borrow(long userId, long copyId, int expectedStatus) throws Exception {
        return json(admin(post("/api/v1/borrowings"))
                .content("{\"userId\": %d, \"copyId\": %d}".formatted(userId, copyId)), expectedStatus);
    }

    private JsonNode giveBack(long borrowingId, int expectedStatus) throws Exception {
        return json(admin(post("/api/v1/borrowings/" + borrowingId + "/return")), expectedStatus);
    }

    private long createStudent() {
        return createAccount("user");
    }

    private long createAccount(String role) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (first_name, last_name, email, role) VALUES (?, ?, ?, ?::user_role) RETURNING id",
                Long.class, "Loan", "Test", "loan-" + UUID.randomUUID() + "@example.com", role);
    }

    /** {@code damaged} has no API: like the librarians, the test writes it in SQL. */
    private void setCopyStatus(long copyId, String status) {
        entityManager.flush();
        jdbcTemplate.update("UPDATE copy SET status = ?::copy_status WHERE id = ?", status, copyId);
        entityManager.clear();
    }

    private void setDueDate(long borrowingId, int daysFromToday) {
        jdbcTemplate.update(
                "UPDATE borrowing SET start_date = current_date - 20, end_date = current_date + ? WHERE id = ?",
                daysFromToday, borrowingId);
    }

    private long insertPendingHold(long bookId, long userId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO hold (book_id, library_id, user_id, status) VALUES (?, ?, ?, 'pending') RETURNING id",
                Long.class, bookId, preschool(), userId);
    }

    private String copyStatus(long copyId) {
        return jdbcTemplate.queryForObject("SELECT status::text FROM copy WHERE id = ?", String.class, copyId);
    }

    private String holdStatus(long holdId) {
        return jdbcTemplate.queryForObject("SELECT status::text FROM hold WHERE id = ?", String.class, holdId);
    }

    private String loanStatus(long borrowingId) {
        return jdbcTemplate.queryForObject("SELECT status::text FROM borrowing WHERE id = ?", String.class, borrowingId);
    }

    private long loansInProgress(long copyId) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM borrowing WHERE copy_id = ? AND status IN ('borrowed', 'overdue')",
                Long.class, copyId);
    }

    private long preschool() {
        return jdbcTemplate.queryForObject("SELECT id FROM library WHERE name = 'Preschool'", Long.class);
    }

    private JsonNode json(MockHttpServletRequestBuilder request, int expectedStatus) throws Exception {
        String body = mockMvc.perform(request)
                .andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString();
        return body.isEmpty() ? objectMapper.nullNode() : objectMapper.readTree(body);
    }

    private static MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder request) {
        return request
                .with(user(ADMIN).roles("ADMIN"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON);
    }
}
