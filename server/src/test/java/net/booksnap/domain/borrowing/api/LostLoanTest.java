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

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <p><strong>Needs the development database up</strong> ({@code docker compose up -d db}).
 *
 * <p>{@code @Transactional}: {@code lifecycle_event} is append-only, so everything a test
 * writes must be rolled back. MockMvc shares the test's {@code EntityManager}: a request
 * therefore sees what earlier requests cached, and a raw SQL update is invisible to the
 * service unless the context is flushed before it and cleared after it. {@link #afterWrite()}
 * stands in for the boundary between two real requests.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LostLoanTest {

    private static final String ADMIN = "admin@booksnap.net";
    private static final String LIBRARIAN = "librarian@booksnap.net";
    private static final String STUDENT = "student@booksnap.net";
    private static final long ABSENT_ID = 999999999L;
    private static final String ALREADY_CLOSED = "This loan is already closed.";
    private static final String LAST_NAME = "Dupont";

    private record Book(long bookId, long copyId, String title, String code) {}

    private record Loan(long id, long copyId, long userId, String firstName) {}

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
    @DisplayName("feat-10: a librarian marks a loan as lost")
    void librarianMarksALoanAsLost() throws Exception {
        Book book = createBook();
        Loan loan = borrow(book.copyId());

        JsonNode closed = json(as(post("/api/v1/borrowings/" + loan.id() + "/lost"), LIBRARIAN, "LIBRARIAN"), 200);

        assertThat(closed.get("id").asLong()).isEqualTo(loan.id());
        assertThat(closed.get("copyId").asLong()).isEqualTo(book.copyId());
        assertThat(closed.get("userId").asLong()).isEqualTo(loan.userId());
        assertThat(closed.get("status").asText()).isEqualTo("lost");
        assertThat(LocalDate.parse(closed.get("lostOn").asText())).isEqualTo(LocalDate.now());
        assertThat(closed.get("copyStatus").asText()).isEqualTo("lost");
        afterWrite();
        assertThat(borrowingStatus(loan.id())).isEqualTo("lost");
        assertThat(copyStatus(book.copyId())).isEqualTo("lost");
        JsonNode loans = json(admin(get("/api/v1/borrowings").param("q", loan.firstName())), 200);
        assertThat(loans.get("data")).isEmpty();
    }

    @Test
    @DisplayName("feat-10: students no longer see the copy")
    void studentsNoLongerSeeTheCopy() throws Exception {
        Book book = createBook();
        long second = addCopy(book.bookId());
        Loan loan = borrow(book.copyId());

        markLost(loan);

        JsonNode copies = json(as(get("/api/v1/books/" + book.bookId() + "/copies"), STUDENT, "USER"), 200);
        assertThat(copyIds(copies)).containsExactly(second);
    }

    @Test
    @DisplayName("feat-10: the book whose last copy is lost leaves the students' catalogue")
    void bookWhoseLastCopyIsLostLeavesTheStudentsCatalogue() throws Exception {
        Book book = createBook();
        Loan loan = borrow(book.copyId());

        markLost(loan);

        JsonNode studentSearch = json(as(get("/api/v1/books/search").param("q", book.title()), STUDENT, "USER"), 200);
        assertThat(bookIds(studentSearch)).doesNotContain(book.bookId());
        mockMvc.perform(as(get("/api/v1/books/" + book.bookId()), STUDENT, "USER"))
                .andExpect(status().isNotFound());

        JsonNode librarianSearch = json(as(get("/api/v1/books/search").param("q", book.title()), LIBRARIAN, "LIBRARIAN"), 200);
        assertThat(bookIds(librarianSearch)).contains(book.bookId());
        JsonNode copies = json(as(get("/api/v1/books/" + book.bookId() + "/copies"), LIBRARIAN, "LIBRARIAN"), 200);
        JsonNode lostCopy = findById(copies.get("data"), book.copyId());
        assertThat(lostCopy).isNotNull();
        assertThat(lostCopy.get("status").asText()).isEqualTo("lost");
    }

    @Test
    @DisplayName("feat-10: an overdue loan can be marked as lost")
    void overdueLoanCanBeMarkedAsLost() throws Exception {
        Book book = createBook();
        Loan loan = borrow(book.copyId());
        makeOverdue(loan);
        JsonNode before = json(admin(get("/api/v1/borrowings").param("status", "overdue").param("q", loan.firstName())), 200);
        assertThat(before.get("data")).hasSize(1);

        markLost(loan);

        JsonNode late = json(admin(get("/api/v1/borrowings").param("status", "overdue").param("q", loan.firstName())), 200);
        assertThat(late.get("data")).isEmpty();
        assertThat(copyStatus(book.copyId())).isEqualTo("lost");
    }

    @Test
    @DisplayName("feat-10: a damaged copy that was borrowed becomes lost")
    void damagedCopyThatWasBorrowedBecomesLost() throws Exception {
        Book book = createBook();
        entityManager.flush();
        jdbcTemplate.update("UPDATE copy SET status = 'damaged' WHERE id = ?", book.copyId());
        entityManager.clear();
        Loan loan = borrow(book.copyId());
        entityManager.flush();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT pre_borrow_copy_status::text FROM borrowing WHERE id = ?", String.class, loan.id()))
                .isEqualTo("damaged");

        JsonNode closed = markLost(loan);

        assertThat(closed.get("copyStatus").asText()).isEqualTo("lost");
        assertThat(copyStatus(book.copyId())).isEqualTo("lost");
    }

    @Test
    @DisplayName("feat-10: the queue is not served")
    void queueIsNotServed() throws Exception {
        Book book = createBook();
        long secondCopy = addCopy(book.bookId());
        Loan clara = borrow(book.copyId());
        borrow(secondCopy);
        entityManager.flush();
        long hold = insertPendingHold(book.bookId(), createStudent().userId());

        markLost(clara);

        Map<String, Object> row = holdRow(hold);
        assertThat(row.get("status")).isEqualTo("pending");
        assertThat(row.get("copy_id")).isNull();
        assertThat(copyStatus(book.copyId())).isEqualTo("lost");
    }

    @Test
    @DisplayName("feat-10: the reservation is served by the other copy when it comes back")
    void reservationIsServedByTheOtherCopyWhenItComesBack() throws Exception {
        Book book = createBook();
        long secondCopy = addCopy(book.bookId());
        Loan clara = borrow(book.copyId());
        Loan emma = borrow(secondCopy);
        entityManager.flush();
        long hold = insertPendingHold(book.bookId(), createStudent().userId());
        markLost(clara);

        JsonNode returned = json(admin(post("/api/v1/borrowings/" + emma.id() + "/return")), 200);

        assertThat(returned.get("promotedHoldId").asLong()).isEqualTo(hold);
        entityManager.flush();
        Map<String, Object> row = holdRow(hold);
        assertThat(row.get("status")).isEqualTo("active");
        assertThat(((Number) row.get("copy_id")).longValue()).isEqualTo(secondCopy);
    }

    @Test
    @DisplayName("feat-10: a lost loan never becomes overdue")
    void lostLoanNeverBecomesOverdue() throws Exception {
        Book book = createBook();
        Loan loan = borrow(book.copyId());
        markLost(loan);
        entityManager.flush();
        jdbcTemplate.update("UPDATE borrowing SET start_date = current_date - 10, end_date = current_date - 3 WHERE id = ?",
                loan.id());
        entityManager.clear();

        overdueBorrowingScheduler.markOverdueBorrowings();

        entityManager.flush();
        assertThat(borrowingStatus(loan.id())).isEqualTo("lost");
        JsonNode late = json(admin(get("/api/v1/borrowings").param("status", "overdue").param("q", loan.firstName())), 200);
        assertThat(late.get("data")).isEmpty();
    }

    @Test
    @DisplayName("feat-10: a lost copy that is found goes back on the shelf, the loan stays lost")
    void lostCopyThatIsFoundGoesBackOnTheShelfAndTheLoanStaysLost() throws Exception {
        Book book = createBook();
        Loan loan = borrow(book.copyId());
        markLost(loan);

        mockMvc.perform(as(put("/api/v1/copies/" + book.copyId()), LIBRARIAN, "LIBRARIAN")
                        .content("{\"status\": \"available\"}"))
                .andExpect(status().is2xxSuccessful());
        afterWrite();

        assertThat(copyStatus(book.copyId())).isEqualTo("available");
        JsonNode loans = json(admin(get("/api/v1/borrowings").param("q", loan.firstName())), 200);
        assertThat(loans.get("data")).isEmpty();
        JsonNode history = json(as(get("/api/v1/copies/" + book.copyId() + "/history"), LIBRARIAN, "LIBRARIAN"), 200);
        List<JsonNode> lostEvents = eventsOfType(history, "lost");
        assertThat(lostEvents).hasSize(1);
        assertThat(lostEvents.get(0).get("student").get("id").asLong()).isEqualTo(loan.userId());
    }

    @Test
    @DisplayName("feat-10: the API refuses a loan already closed (returned loan marked as lost)")
    void apiRefusesAReturnedLoanMarkedAsLost() throws Exception {
        Book book = createBook();
        Loan loan = borrow(book.copyId());
        json(admin(post("/api/v1/borrowings/" + loan.id() + "/return")), 200);
        afterWrite();
        String borrowingBefore = borrowingStatus(loan.id());
        String copyBefore = copyStatus(book.copyId());
        assertThat(borrowingBefore).isEqualTo("returned");

        JsonNode error = json(admin(post("/api/v1/borrowings/" + loan.id() + "/lost")), 409);

        assertThat(error.get("message").asText()).isEqualTo(ALREADY_CLOSED);
        entityManager.flush();
        assertThat(borrowingStatus(loan.id())).isEqualTo(borrowingBefore);
        assertThat(copyStatus(book.copyId())).isEqualTo(copyBefore);
    }

    @Test
    @DisplayName("feat-10: the API refuses a loan already closed (lost loan marked as lost)")
    void apiRefusesALostLoanMarkedAsLost() throws Exception {
        Book book = createBook();
        Loan loan = borrow(book.copyId());
        markLost(loan);
        String borrowingBefore = borrowingStatus(loan.id());
        String copyBefore = copyStatus(book.copyId());
        assertThat(borrowingBefore).isEqualTo("lost");

        JsonNode error = json(admin(post("/api/v1/borrowings/" + loan.id() + "/lost")), 409);

        assertThat(error.get("message").asText()).isEqualTo(ALREADY_CLOSED);
        entityManager.flush();
        assertThat(borrowingStatus(loan.id())).isEqualTo(borrowingBefore);
        assertThat(copyStatus(book.copyId())).isEqualTo(copyBefore);
    }

    @Test
    @DisplayName("feat-10: the API refuses a loan already closed (lost loan returned)")
    void apiRefusesALostLoanReturned() throws Exception {
        Book book = createBook();
        Loan loan = borrow(book.copyId());
        markLost(loan);
        String borrowingBefore = borrowingStatus(loan.id());
        String copyBefore = copyStatus(book.copyId());
        assertThat(borrowingBefore).isEqualTo("lost");

        JsonNode error = json(admin(post("/api/v1/borrowings/" + loan.id() + "/return")), 409);

        assertThat(error.get("status").asInt()).isEqualTo(409);
        entityManager.flush();
        assertThat(borrowingStatus(loan.id())).isEqualTo(borrowingBefore);
        assertThat(copyStatus(book.copyId())).isEqualTo(copyBefore);
    }

    @Test
    @DisplayName("feat-10: an unknown loan")
    void unknownLoan() throws Exception {
        JsonNode error = json(as(post("/api/v1/borrowings/" + ABSENT_ID + "/lost"), LIBRARIAN, "LIBRARIAN"), 404);

        assertThat(error.get("status").asInt()).isEqualTo(404);
        assertThat(error.get("message").asText()).isNotBlank();
    }

    @Test
    @DisplayName("feat-10: a student cannot mark a loan as lost")
    void studentCannotMarkALoanAsLost() throws Exception {
        Book book = createBook();
        Loan loan = borrow(book.copyId());

        mockMvc.perform(as(post("/api/v1/borrowings/" + loan.id() + "/lost"), STUDENT, "USER"))
                .andExpect(status().isForbidden());

        entityManager.flush();
        assertThat(borrowingStatus(loan.id())).isEqualTo("borrowed");
    }

    @Test
    @DisplayName("feat-10: declaring a borrowed copy lost points to marking the loan as lost")
    void declaringABorrowedCopyLostPointsToMarkingTheLoanAsLost() throws Exception {
        Book book = createBook();
        Loan loan = borrow(book.copyId());

        JsonNode error = json(as(put("/api/v1/copies/" + book.copyId()), LIBRARIAN, "LIBRARIAN")
                .content("{\"status\": \"lost\"}"), 409);

        assertThat(error.get("message").asText())
                .isEqualTo("This copy of \"" + book.title() + "\" cannot go from borrowed to lost: "
                        + "it is currently borrowed by " + loan.firstName() + " Dupont. "
                        + "Mark the loan as lost from Borrowings.")
                .doesNotContain("Record its return first");
        entityManager.flush();
        assertThat(copyStatus(book.copyId())).isEqualTo("borrowed");
    }

    @Test
    @DisplayName("feat-10: another copy stays at the library, nothing is cancelled (borrowed by another student)")
    void anotherBorrowedCopyKeepsTheHoldPending() throws Exception {
        Book book = createBook();
        long second = addCopy(book.bookId());
        Loan clara = borrow(book.copyId());
        borrow(second);
        long hold = insertPendingHold(book.bookId(), createStudent().userId());

        assertThat(holdsToCancel(clara)).isEmpty();
        markLost(clara);

        assertThat(holdRow(hold).get("status")).isEqualTo("pending");
    }

    @Test
    @DisplayName("feat-10: another copy stays at the library, nothing is cancelled (damaged, on the shelf)")
    void anotherDamagedCopyKeepsTheHoldPending() throws Exception {
        Book book = createBook();
        long second = addCopy(book.bookId());
        entityManager.flush();
        jdbcTemplate.update("UPDATE copy SET status = 'damaged' WHERE id = ?", second);
        entityManager.clear();
        Loan clara = borrow(book.copyId());
        long hold = insertPendingHold(book.bookId(), createStudent().userId());

        assertThat(holdsToCancel(clara)).isEmpty();
        markLost(clara);

        assertThat(holdRow(hold).get("status")).isEqualTo("pending");
    }

    @Test
    @DisplayName("feat-10: another copy stays at the library, nothing is cancelled (on hold for an active hold)")
    void anotherOnHoldCopyKeepsTheHoldPending() throws Exception {
        Book book = createBook();
        long second = addCopy(book.bookId());
        Loan clara = borrow(book.copyId());
        insertActiveHold(book.bookId(), second, createStudent().userId());
        afterWrite();
        assertThat(copyStatus(second)).isEqualTo("on_hold");
        long hold = insertPendingHold(book.bookId(), createStudent().userId());

        assertThat(holdsToCancel(clara)).isEmpty();
        markLost(clara);

        assertThat(holdRow(hold).get("status")).isEqualTo("pending");
    }

    @Test
    @DisplayName("feat-10: a copy in another library does not prevent the cancellation")
    void copyInAnotherLibraryDoesNotPreventTheCancellation() throws Exception {
        Book book = createBook();
        addCopy(book.bookId(), primaryId());
        Loan clara = borrow(book.copyId());
        long hold = insertPendingHold(book.bookId(), createStudent().userId());

        markLost(clara);

        assertThat(holdRow(hold).get("status")).isEqualTo("cancelled");
    }

    @Test
    @DisplayName("feat-10: the holds of other libraries are not touched")
    void holdsOfOtherLibrariesAreNotTouched() throws Exception {
        Book book = createBook();
        long primaryCopy = addCopy(book.bookId(), primaryId());
        Loan clara = borrow(book.copyId());
        borrow(primaryCopy);
        long hold = insertPendingHold(book.bookId(), primaryId(), createStudent().userId());

        assertThat(holdsToCancel(clara)).isEmpty();
        markLost(clara);

        assertThat(holdRow(hold).get("status")).isEqualTo("pending");
    }

    @Test
    @DisplayName("feat-10: the active hold of another copy is not touched")
    void activeHoldOfAnotherCopyIsNotTouched() throws Exception {
        Book book = createBook();
        long second = addCopy(book.bookId());
        Loan clara = borrow(book.copyId());
        long hold = insertActiveHold(book.bookId(), second, createStudent().userId());
        afterWrite();

        markLost(clara);

        Map<String, Object> row = holdRow(hold);
        assertThat(row.get("status")).isEqualTo("active");
        assertThat(((Number) row.get("copy_id")).longValue()).isEqualTo(second);
    }

    @Test
    @DisplayName("feat-10: a hold placed during the confirmation is cancelled too")
    void holdPlacedDuringTheConfirmationIsCancelledToo() throws Exception {
        Book book = createBook();
        Loan clara = borrow(book.copyId());
        assertThat(holdsToCancel(clara)).isEmpty();
        long emma = createStudent().userId();
        long hold = json(admin(post("/api/v1/holds"))
                .content("{\"copyId\": %d, \"userId\": %d}".formatted(book.copyId(), emma)), 201)
                .get("id").asLong();
        afterWrite();

        markLost(clara);

        assertThat(holdRow(hold).get("status")).isEqualTo("cancelled");
    }

    @Test
    @DisplayName("feat-10: a copy that is found does not restore the cancelled holds")
    void foundCopyDoesNotRestoreTheCancelledHolds() throws Exception {
        Book book = createBook();
        Loan clara = borrow(book.copyId());
        long hold = insertPendingHold(book.bookId(), createStudent().userId());
        markLost(clara);

        mockMvc.perform(as(put("/api/v1/copies/" + book.copyId()), LIBRARIAN, "LIBRARIAN")
                        .content("{\"status\": \"available\"}"))
                .andExpect(status().is2xxSuccessful());
        afterWrite();

        assertThat(copyStatus(book.copyId())).isEqualTo("available");
        assertThat(holdRow(hold).get("status")).isEqualTo("cancelled");
    }

    @Test
    @DisplayName("feat-10: the student whose hold was cancelled can hold again")
    void studentWhoseHoldWasCancelledCanHoldAgain() throws Exception {
        Book book = createBook();
        long primaryCopy = addCopy(book.bookId(), primaryId());
        Loan clara = borrow(book.copyId());
        borrow(primaryCopy);
        Student daniel = createStudent();
        long cancelled = insertPendingHold(book.bookId(), daniel.userId());
        markLost(clara);
        assertThat(holdRow(cancelled).get("status")).isEqualTo("cancelled");

        JsonNode hold = json(admin(post("/api/v1/holds"))
                .content("{\"copyId\": %d, \"userId\": %d}".formatted(primaryCopy, daniel.userId())), 201);

        assertThat(hold.get("status").asText()).isEqualTo("pending");
        afterWrite();
        long holdLibrary = jdbcTemplate.queryForObject(
                "SELECT library_id FROM hold WHERE id = ?", Long.class, hold.get("id").asLong());
        assertThat(holdLibrary).isEqualTo(primaryId());
    }

    @Test
    @DisplayName("feat-10: the API refuses to mark the loss, no hold is cancelled")
    void apiRefusesToMarkTheLossAndCancelsNoHold() throws Exception {
        Book book = createBook();
        Loan loan = borrow(book.copyId());
        long hold = insertPendingHold(book.bookId(), createStudent().userId());
        json(admin(post("/api/v1/borrowings/" + loan.id() + "/return")), 200);
        afterWrite();

        json(admin(post("/api/v1/borrowings/" + loan.id() + "/lost")), 409);

        entityManager.flush();
        assertThat(holdRow(hold).get("status")).isNotEqualTo("cancelled");
    }

    @Test
    @DisplayName("feat-10: cancelled holds are listed by status and left out of the default list")
    void cancelledHoldsAreListedByStatusAndLeftOutOfTheDefaultList() throws Exception {
        Book book = createBook();
        Loan clara = borrow(book.copyId());
        Student daniel = createStudent();
        long hold = insertPendingHold(book.bookId(), daniel.userId());
        JsonNode before = json(admin(get("/api/v1/holds").param("q", daniel.firstName())), 200);
        assertThat(holdIds(before)).containsExactly(hold);

        markLost(clara);

        JsonNode defaultList = json(admin(get("/api/v1/holds").param("q", daniel.firstName())), 200);
        assertThat(defaultList.get("data")).isEmpty();
        JsonNode cancelled = json(admin(get("/api/v1/holds")
                .param("status", "cancelled").param("q", daniel.firstName())), 200);
        assertThat(cancelled.get("data")).hasSize(1);
        JsonNode listed = cancelled.get("data").get(0);
        assertThat(listed.get("id").asLong()).isEqualTo(hold);
        assertThat(listed.get("status").asText()).isEqualTo("cancelled");
        assertThat(listed.get("book").get("id").asLong()).isEqualTo(book.bookId());
        assertThat(listed.get("user").get("id").asLong()).isEqualTo(daniel.userId());
    }

    @Test
    @DisplayName("feat-10: the book history lists the hold cancellation after the loss")
    void bookHistoryListsTheHoldCancellationAfterTheLoss() throws Exception {
        Book book = createBook();
        Loan clara = borrow(book.copyId());
        Student daniel = createStudent();
        Student emma = createStudent();
        insertQueuedHold(book.bookId(), daniel.userId(), 2);
        insertQueuedHold(book.bookId(), emma.userId(), 1);

        markLost(clara);

        List<Map<String, Object>> journal = jdbcTemplate.queryForList(
                "SELECT book_id, copy_id, student_id, student_first_name, student_last_name "
                        + "FROM lifecycle_event WHERE type::text = 'hold_cancelled' AND book_id = ?",
                book.bookId());
        assertThat(journal).hasSize(2);
        assertThat(journal).allSatisfy(event -> {
            assertThat(((Number) event.get("book_id")).longValue()).isEqualTo(book.bookId());
            assertThat(event.get("copy_id")).isNull();
            assertThat(event.get("student_last_name")).isEqualTo(LAST_NAME);
        });
        assertThat(journal).extracting(event -> event.get("student_first_name"))
                .containsExactlyInAnyOrder(daniel.firstName(), emma.firstName());

        JsonNode history = json(as(get("/api/v1/books/" + book.bookId() + "/history"), LIBRARIAN, "LIBRARIAN"), 200);
        List<String> types = new ArrayList<>();
        history.get("data").forEach(event -> types.add(event.get("type").asText()));
        int lost = types.indexOf("lost");
        assertThat(lost).isNotNegative();
        assertThat(types.stream().filter("hold_cancelled"::equals)).hasSize(2);
        assertThat(types.indexOf("hold_cancelled")).isGreaterThan(lost);
        List<JsonNode> cancellations = eventsOfType(history, "hold_cancelled");
        assertThat(cancellations).extracting(event -> event.get("student").get("firstName").asText())
                .containsExactlyInAnyOrder(daniel.firstName(), emma.firstName());
        assertThat(cancellations).allSatisfy(event -> {
            assertThat(event.get("student").get("lastName").asText()).isEqualTo(LAST_NAME);
            assertThat(event.get("copy") == null || event.get("copy").isNull()).isTrue();
        });
    }

    @Test
    @DisplayName("feat-10: the preview names the library and the holds to cancel in queue order")
    void previewNamesTheLibraryAndTheHoldsToCancelInQueueOrder() throws Exception {
        Book book = createBook();
        Loan clara = borrow(book.copyId());
        Student daniel = createStudent();
        Student emma = createStudent();
        Student frank = createStudent();
        long frankHold = insertQueuedHold(book.bookId(), frank.userId(), 1);
        long danielHold = insertQueuedHold(book.bookId(), daniel.userId(), 3);
        long emmaHold = insertQueuedHold(book.bookId(), emma.userId(), 2);

        JsonNode preview = json(as(get("/api/v1/borrowings/" + clara.id() + "/lost-preview"), LIBRARIAN, "LIBRARIAN"), 200);

        assertThat(preview.get("libraryName").asText()).isEqualTo("Preschool");
        JsonNode holds = preview.get("holdsToCancel");
        assertThat(holds).hasSize(3);
        assertThat(holds.get(0).get("holdId").asLong()).isEqualTo(danielHold);
        assertThat(holds.get(1).get("holdId").asLong()).isEqualTo(emmaHold);
        assertThat(holds.get(2).get("holdId").asLong()).isEqualTo(frankHold);
        assertThat(holds.get(0).get("userId").asLong()).isEqualTo(daniel.userId());
        assertThat(holds.get(0).get("firstName").asText()).isEqualTo(daniel.firstName());
        assertThat(holds.get(0).get("lastName").asText()).isEqualTo(LAST_NAME);
    }

    @Test
    @DisplayName("feat-10: the preview of a loan that is already closed announces nothing")
    void previewOfAClosedLoanAnnouncesNothing() throws Exception {
        Book book = createBook();
        Loan clara = borrow(book.copyId());
        markLost(clara);
        insertPendingHold(book.bookId(), createStudent().userId());

        assertThat(holdsToCancel(clara)).isEmpty();
    }

    @Test
    @DisplayName("feat-10: the preview of an unknown loan")
    void previewOfAnUnknownLoan() throws Exception {
        Book book = createBook();
        Loan clara = borrow(book.copyId());
        holdsToCancel(clara);

        JsonNode error = json(as(get("/api/v1/borrowings/" + ABSENT_ID + "/lost-preview"), LIBRARIAN, "LIBRARIAN"), 404);

        assertThat(error.get("status").asInt()).isEqualTo(404);
        assertThat(error.get("message").asText()).isNotBlank();
    }

    private Book createBook() throws Exception {
        String suffix = UUID.randomUUID().toString();
        String title = "US01 lost " + suffix;
        JsonNode created = json(admin(post("/api/v1/books"))
                .content("""
                        {"title": "%s", "isFiction": true, "genres": ["US01 Genre %s"],
                         "authors": ["US01 Author %s"], "libraryId": %d, "sectionName": "Fiction"}
                        """.formatted(title, suffix, suffix, preschoolId())), 201);
        return new Book(created.get("bookId").asLong(), created.get("copyId").asLong(), title,
                created.get("identificationCode").asText());
    }

    private long addCopy(long bookId) throws Exception {
        return addCopy(bookId, preschoolId());
    }

    private long addCopy(long bookId, long libraryId) throws Exception {
        return json(admin(post("/api/v1/copies"))
                .content("""
                        {"bookId": %d, "libraryId": %d, "sectionName": "Fiction", "status": "available"}
                        """.formatted(bookId, libraryId)), 201).get("copyId").asLong();
    }

    private record Student(long userId, String firstName) {}

    private Student createStudent() {
        String firstName = "Lost" + UUID.randomUUID().toString().substring(0, 8);
        long id = jdbcTemplate.queryForObject(
                "INSERT INTO users (first_name, last_name, email) VALUES (?, ?, ?) RETURNING id",
                Long.class, firstName, LAST_NAME, "us01-" + UUID.randomUUID() + "@example.com");
        return new Student(id, firstName);
    }

    private Loan borrow(long copyId) throws Exception {
        Student student = createStudent();
        long id = json(admin(post("/api/v1/borrowings"))
                .content("{\"userId\": %d, \"copyId\": %d}".formatted(student.userId(), copyId)), 201)
                .get("id").asLong();
        afterWrite();
        return new Loan(id, copyId, student.userId(), student.firstName());
    }

    private JsonNode markLost(Loan loan) throws Exception {
        JsonNode closed = json(admin(post("/api/v1/borrowings/" + loan.id() + "/lost")), 200);
        afterWrite();
        return closed;
    }

    private void makeOverdue(Loan loan) {
        entityManager.flush();
        jdbcTemplate.update("UPDATE borrowing SET status = 'overdue', start_date = current_date - 10, "
                + "end_date = current_date - 3 WHERE id = ?", loan.id());
        entityManager.clear();
    }

    private void afterWrite() {
        entityManager.flush();
        entityManager.clear();
    }

    private long insertPendingHold(long bookId, long userId) {
        return insertPendingHold(bookId, preschoolId(), userId);
    }

    private long insertPendingHold(long bookId, long libraryId, long userId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO hold (book_id, library_id, user_id, status) VALUES (?, ?, ?, 'pending') RETURNING id",
                Long.class, bookId, libraryId, userId);
    }

    private long insertQueuedHold(long bookId, long userId, int hoursAgo) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO hold (book_id, library_id, user_id, status, created_date) "
                        + "VALUES (?, ?, ?, 'pending', now() - (? * interval '1 hour')) RETURNING id",
                Long.class, bookId, preschoolId(), userId, hoursAgo);
    }

    private long insertActiveHold(long bookId, long copyId, long userId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO hold (book_id, library_id, user_id, copy_id, status, start_date, end_date) "
                        + "VALUES (?, ?, ?, ?, 'active', current_date, current_date + 7) RETURNING id",
                Long.class, bookId, preschoolId(), userId, copyId);
    }

    private JsonNode holdsToCancel(Loan loan) throws Exception {
        return json(as(get("/api/v1/borrowings/" + loan.id() + "/lost-preview"), LIBRARIAN, "LIBRARIAN"), 200)
                .get("holdsToCancel");
    }

    private static List<Long> holdIds(JsonNode holds) {
        List<Long> ids = new ArrayList<>();
        holds.get("data").forEach(hold -> ids.add(hold.get("id").asLong()));
        return ids;
    }

    private long primaryId() {
        return jdbcTemplate.queryForObject("SELECT id FROM library WHERE name = 'Primary'", Long.class);
    }

    private Map<String, Object> holdRow(long holdId) {
        return jdbcTemplate.queryForMap("SELECT status::text AS status, copy_id FROM hold WHERE id = ?", holdId);
    }

    private String copyStatus(long copyId) {
        return jdbcTemplate.queryForObject("SELECT status::text FROM copy WHERE id = ?", String.class, copyId);
    }

    private String borrowingStatus(long borrowingId) {
        return jdbcTemplate.queryForObject("SELECT status::text FROM borrowing WHERE id = ?", String.class, borrowingId);
    }

    private long preschoolId() {
        return jdbcTemplate.queryForObject("SELECT id FROM library WHERE name = 'Preschool'", Long.class);
    }

    private static List<Long> copyIds(JsonNode copies) {
        List<Long> ids = new ArrayList<>();
        copies.get("data").forEach(copy -> ids.add(copy.get("id").asLong()));
        return ids;
    }

    private static List<Long> bookIds(JsonNode search) {
        List<Long> ids = new ArrayList<>();
        search.get("data").forEach(book -> ids.add(book.get("id").asLong()));
        return ids;
    }

    private static JsonNode findById(JsonNode rows, long id) {
        for (JsonNode row : rows) {
            if (row.get("id").asLong() == id) {
                return row;
            }
        }
        return null;
    }

    private static List<JsonNode> eventsOfType(JsonNode history, String type) {
        List<JsonNode> matching = new ArrayList<>();
        history.get("data").forEach(event -> {
            if (type.equals(event.get("type").asText())) {
                matching.add(event);
            }
        });
        return matching;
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
