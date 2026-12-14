package net.booksnap.domain.book.api;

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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Deleting a book or a copy is logical ({@code deleted_at}): a loan or hold in progress
 * blocks it, a closed history does not.
 *
 * <p><strong>Needs the development database up</strong> ({@code docker compose up -d db}).
 *
 * <p>{@code @Transactional}: {@code lifecycle_event} is append-only, so everything a test
 * writes must be rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BookAndCopyDeletionTest {

    private static final String ADMIN = "admin@booksnap.net";

    private record Book(long bookId, long copyId) {}

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("a copy with a loan in progress cannot be deleted")
    void copyWithALoanInProgressCannotBeDeleted() throws Exception {
        Book book = createBook();
        borrow(book.copyId());

        deleteCopy(book.copyId(), 409);

        entityManager.flush();
        assertThat(copyDeletedAt(book.copyId())).isNull();
    }

    @Test
    @DisplayName("a copy set aside for a hold cannot be deleted")
    void copySetAsideCannotBeDeleted() throws Exception {
        Book book = createBook();
        long loan = borrow(book.copyId());
        entityManager.flush();
        insertPendingHold(book.bookId());
        giveBack(loan);
        entityManager.flush();
        assertThat(copyStatus(book.copyId())).isEqualTo("on_hold");

        deleteCopy(book.copyId(), 409);

        entityManager.flush();
        assertThat(copyDeletedAt(book.copyId())).isNull();
    }

    @Test
    @DisplayName("a copy whose loans are all closed can be deleted, and its status is left alone")
    void copyWithClosedLoansCanBeDeleted() throws Exception {
        Book book = createBook();
        giveBack(borrow(book.copyId()));

        deleteCopy(book.copyId(), 204);

        entityManager.flush();
        assertThat(copyDeletedAt(book.copyId())).isNotNull();
        assertThat(copyStatus(book.copyId())).isEqualTo("available");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM borrowing WHERE copy_id = ?", Long.class, book.copyId())).isEqualTo(1);
    }

    @Test
    @DisplayName("a book with a loan in progress cannot be deleted")
    void bookWithALoanInProgressCannotBeDeleted() throws Exception {
        Book book = createBook();
        addCopy(book);
        borrow(book.copyId());

        deleteBook(book.bookId(), 409);

        entityManager.flush();
        assertThat(bookDeletedAt(book.bookId())).isNull();
    }

    @Test
    @DisplayName("a book with a hold waiting in the queue cannot be deleted")
    void bookWithAPendingHoldCannotBeDeleted() throws Exception {
        Book book = createBook();
        entityManager.flush();
        // Inserted directly: no copy is attached to a pending hold, so nothing else is in progress
        insertPendingHold(book.bookId());

        deleteBook(book.bookId(), 409);

        entityManager.flush();
        assertThat(bookDeletedAt(book.bookId())).isNull();
    }

    @Test
    @DisplayName("deleting a book deletes its copies with it")
    void deletingABookDeletesItsCopies() throws Exception {
        Book book = createBook();
        long second = addCopy(book);
        giveBack(borrow(second));

        deleteBook(book.bookId(), 204);

        entityManager.flush();
        Object bookDeletedAt = bookDeletedAt(book.bookId());
        assertThat(bookDeletedAt).isNotNull();
        assertThat(copyDeletedAt(book.copyId())).isEqualTo(bookDeletedAt);
        assertThat(copyDeletedAt(second)).isEqualTo(bookDeletedAt);
    }

    private Book createBook() throws Exception {
        String suffix = UUID.randomUUID().toString();
        JsonNode created = json(admin(post("/api/v1/books"))
                .content("""
                        {"title": "Deletion %s", "isFiction": true, "genres": ["Deletion Genre %s"],
                         "authors": ["Deletion Author %s"], "libraryId": %d, "sectionName": "Fiction"}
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

    private long borrow(long copyId) throws Exception {
        return json(admin(post("/api/v1/borrowings"))
                .content("{\"userId\": %d, \"copyId\": %d}".formatted(createStudent(), copyId)), 201)
                .get("id").asLong();
    }

    private void giveBack(long borrowingId) throws Exception {
        json(admin(post("/api/v1/borrowings/" + borrowingId + "/return")), 200);
    }


    private void deleteCopy(long copyId, int expectedStatus) throws Exception {
        mockMvc.perform(admin(delete("/api/v1/copies/" + copyId))).andExpect(status().is(expectedStatus));
    }

    private void deleteBook(long bookId, int expectedStatus) throws Exception {
        mockMvc.perform(admin(delete("/api/v1/books/" + bookId))).andExpect(status().is(expectedStatus));
    }

    private long createStudent() {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (first_name, last_name, email) VALUES (?, ?, ?) RETURNING id",
                Long.class, "Deletion", "Test", "deletion-" + UUID.randomUUID() + "@example.com");
    }

    private long insertPendingHold(long bookId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO hold (book_id, library_id, user_id, status) VALUES (?, ?, ?, 'pending') RETURNING id",
                Long.class, bookId, preschool(), createStudent());
    }


    private String copyStatus(long copyId) {
        return jdbcTemplate.queryForObject("SELECT status::text FROM copy WHERE id = ?", String.class, copyId);
    }

    private Object copyDeletedAt(long copyId) {
        return jdbcTemplate.queryForObject("SELECT deleted_at FROM copy WHERE id = ?", Object.class, copyId);
    }

    private Object bookDeletedAt(long bookId) {
        return jdbcTemplate.queryForObject("SELECT deleted_at FROM book WHERE id = ?", Object.class, bookId);
    }

    private long preschool() {
        return jdbcTemplate.queryForObject("SELECT id FROM library WHERE name = 'Preschool'", Long.class);
    }

    private JsonNode json(MockHttpServletRequestBuilder request, int expectedStatus) throws Exception {
        String body = mockMvc.perform(request)
                .andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    private static MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder request) {
        return request
                .with(user(ADMIN).roles("ADMIN"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON);
    }
}
