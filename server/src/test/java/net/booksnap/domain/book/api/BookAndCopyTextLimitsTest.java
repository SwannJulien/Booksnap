package net.booksnap.domain.book.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <p><strong>Needs the development database up</strong> ({@code docker compose up -d db}).
 *
 * <p>Each refused request carries exactly one value over the limit:
 * {@code handleValidationExceptions} joins every failing message, in no guaranteed order.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BookAndCopyTextLimitsTest {

    private static final String LIBRARIAN = "librarian@example.com";
    private static final String TITLE_TOO_LONG = "Title must be at most 255 characters.";
    private static final String PUBLISHER_TOO_LONG = "Publisher must be at most 255 characters.";
    private static final String SECTION_TOO_LONG = "Section name must be at most 255 characters.";
    private static final String AUTHOR_TOO_LONG = "Author names must be at most 255 characters.";
    private static final String GENRE_TOO_LONG = "Genre names must be at most 255 characters.";

    private record Book(long bookId, long copyId, String title, String author) {}

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("feat-12: a book title over 255 characters is refused with its message (creation)")
    void titleOver255IsRefusedOnCreation() throws Exception {
        String title = letters(256);

        assertRefused(librarian(post("/api/v1/books")).content(newBook(title, author()).toString()), TITLE_TOO_LONG);

        assertThat(count("SELECT count(*) FROM book WHERE title = ?", title)).isZero();
    }

    @Test
    @DisplayName("feat-12: a book title over 255 characters is refused with its message (update)")
    void titleOver255IsRefusedOnUpdate() throws Exception {
        Book book = createBook();

        ObjectNode update = update(book).put("title", letters(256));
        assertRefused(librarian(put("/api/v1/books/" + book.bookId())).content(update.toString()), TITLE_TOO_LONG);

        entityManager.flush();
        assertThat(jdbcTemplate.queryForObject("SELECT title FROM book WHERE id = ?", String.class, book.bookId()))
                .isEqualTo(book.title());
    }

    @Test
    @DisplayName("feat-12: a book title of 255 characters is accepted whole")
    void titleOf255IsAcceptedWhole() throws Exception {
        String title = letters(255);

        JsonNode created = json(librarian(post("/api/v1/books")).content(newBook(title, author()).toString()), 201);

        entityManager.flush();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT title FROM book WHERE id = ?", String.class, created.get("bookId").asLong()))
                .isEqualTo(title);
    }

    @Test
    @DisplayName("feat-12: a publisher over 255 characters is refused with its message (creation)")
    void publisherOver255IsRefusedOnCreation() throws Exception {
        ObjectNode book = newBook(letters(20), author()).put("publisher", letters(256));

        assertRefused(librarian(post("/api/v1/books")).content(book.toString()), PUBLISHER_TOO_LONG);
    }

    @Test
    @DisplayName("feat-12: a publisher over 255 characters is refused with its message (update)")
    void publisherOver255IsRefusedOnUpdate() throws Exception {
        Book book = createBook();

        ObjectNode update = update(book).put("publisher", letters(256));
        assertRefused(librarian(put("/api/v1/books/" + book.bookId())).content(update.toString()), PUBLISHER_TOO_LONG);
    }

    @Test
    @DisplayName("feat-12: a section over 255 characters is refused with its message (book creation)")
    void sectionOver255IsRefusedOnBookCreation() throws Exception {
        String title = letters(20);
        ObjectNode book = newBook(title, author()).put("sectionName", letters(256));

        assertRefused(librarian(post("/api/v1/books")).content(book.toString()), SECTION_TOO_LONG);

        assertThat(count("SELECT count(*) FROM book WHERE title = ?", title)).isZero();
    }

    @Test
    @DisplayName("feat-12: a section over 255 characters is refused with its message (copy creation)")
    void sectionOver255IsRefusedOnCopyCreation() throws Exception {
        Book book = createBook();
        entityManager.flush();
        long copiesBefore = count("SELECT count(*) FROM copy WHERE book_id = ?", book.bookId());

        ObjectNode copy = objectMapper.createObjectNode()
                .put("bookId", book.bookId())
                .put("libraryId", preschool())
                .put("sectionName", letters(256))
                .put("status", "available");
        assertRefused(librarian(post("/api/v1/copies")).content(copy.toString()), SECTION_TOO_LONG);

        entityManager.flush();
        assertThat(count("SELECT count(*) FROM copy WHERE book_id = ?", book.bookId())).isEqualTo(copiesBefore);
    }

    @Test
    @DisplayName("feat-12: a section over 255 characters is refused with its message (copy update)")
    void sectionOver255IsRefusedOnCopyUpdate() throws Exception {
        Book book = createBook();

        ObjectNode copy = objectMapper.createObjectNode().put("sectionName", letters(256));
        assertRefused(librarian(put("/api/v1/copies/" + book.copyId())).content(copy.toString()), SECTION_TOO_LONG);

        entityManager.flush();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT section_name FROM copy WHERE id = ?", String.class, book.copyId()))
                .isEqualTo("Fiction");
    }

    @Test
    @DisplayName("feat-12: an author name over 255 characters is refused with its message (creation)")
    void authorOver255IsRefusedOnCreation() throws Exception {
        String shortAuthor = author();
        String longAuthor = letters(256);
        ObjectNode book = newBook(letters(20), shortAuthor);
        book.putArray("authors").add(shortAuthor).add(longAuthor);

        assertRefused(librarian(post("/api/v1/books")).content(book.toString()), AUTHOR_TOO_LONG);

        assertThat(count("SELECT count(*) FROM author WHERE name = ?", shortAuthor)).isZero();
        assertThat(count("SELECT count(*) FROM author WHERE name = ?", longAuthor)).isZero();
    }

    @Test
    @DisplayName("feat-12: an author name over 255 characters is refused with its message (update)")
    void authorOver255IsRefusedOnUpdate() throws Exception {
        Book book = createBook();
        String longAuthor = letters(256);

        ObjectNode update = update(book);
        update.putArray("authors").add(book.author()).add(longAuthor);
        assertRefused(librarian(put("/api/v1/books/" + book.bookId())).content(update.toString()), AUTHOR_TOO_LONG);

        entityManager.flush();
        assertThat(count("SELECT count(*) FROM author WHERE name = ?", longAuthor)).isZero();
    }

    @Test
    @DisplayName("feat-12: a genre name over 255 characters is refused with its message (creation)")
    void genreOver255IsRefusedOnCreation() throws Exception {
        String shortGenre = letters(20);
        String longGenre = letters(256);
        ObjectNode book = newBook(letters(20), author());
        book.putArray("genres").add(shortGenre).add(longGenre);

        assertRefused(librarian(post("/api/v1/books")).content(book.toString()), GENRE_TOO_LONG);

        assertThat(count("SELECT count(*) FROM genre WHERE name = ?", shortGenre)).isZero();
        assertThat(count("SELECT count(*) FROM genre WHERE name = ?", longGenre)).isZero();
    }

    @Test
    @DisplayName("feat-12: a genre name over 255 characters is refused with its message (update)")
    void genreOver255IsRefusedOnUpdate() throws Exception {
        Book book = createBook();
        String shortGenre = letters(20);
        String longGenre = letters(256);

        ObjectNode update = update(book);
        update.putArray("genres").add(shortGenre).add(longGenre);
        assertRefused(librarian(put("/api/v1/books/" + book.bookId())).content(update.toString()), GENRE_TOO_LONG);

        entityManager.flush();
        assertThat(count("SELECT count(*) FROM genre WHERE name = ?", shortGenre)).isZero();
        assertThat(count("SELECT count(*) FROM genre WHERE name = ?", longGenre)).isZero();
    }

    private Book createBook() throws Exception {
        String title = letters(20);
        String author = author();
        JsonNode created = json(librarian(post("/api/v1/books")).content(newBook(title, author).toString()), 201);
        return new Book(created.get("bookId").asLong(), created.get("copyId").asLong(), title, author);
    }

    private ObjectNode newBook(String title, String author) {
        ObjectNode book = objectMapper.createObjectNode()
                .put("title", title)
                .put("isFiction", true)
                .put("libraryId", preschool())
                .put("sectionName", "Fiction");
        book.putArray("genres");
        book.putArray("authors").add(author);
        return book;
    }

    private ObjectNode update(Book book) {
        ObjectNode update = objectMapper.createObjectNode()
                .put("title", book.title())
                .put("isFiction", true);
        update.putArray("genres");
        update.putArray("authors").add(book.author());
        return update;
    }

    private void assertRefused(MockHttpServletRequestBuilder request, String message) throws Exception {
        assertThat(json(request, 400).get("message").asText()).isEqualTo(message);
    }

    private static String letters(int length) {
        StringBuilder text = new StringBuilder();
        for (char c : UUID.randomUUID().toString().replace("-", "").toCharArray()) {
            text.append(Character.isDigit(c) ? (char) ('g' + (c - '0')) : c);
        }
        while (text.length() < length) {
            text.append('a');
        }
        return text.substring(0, length);
    }

    private static String author() {
        return "Limits Author " + letters(12);
    }

    private long count(String sql, Object... args) {
        return jdbcTemplate.queryForObject(sql, Long.class, args);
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

    private static MockHttpServletRequestBuilder librarian(MockHttpServletRequestBuilder request) {
        return request
                .with(user(LIBRARIAN).roles("LIBRARIAN"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON);
    }
}
