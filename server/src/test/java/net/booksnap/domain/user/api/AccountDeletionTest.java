package net.booksnap.domain.user.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import net.booksnap.domain.auth.service.AuthenticatedUser;
import net.booksnap.domain.user.Role;
import net.booksnap.domain.user.User;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
class AccountDeletionTest {

    private static final String ADMIN = "admin@booksnap.net";
    private static final String LIBRARIAN = "librarian@booksnap.net";
    private static final String STUDENT = "student@booksnap.net";
    private static final long ABSENT_ID = 999999999L;
    private static final String ACCOUNT_USED = "This account has been used and cannot be deleted. Deactivate it instead.";
    private static final String OWN_ACCOUNT = "You cannot delete your own account.";

    private record Book(long bookId, long copyId) {}

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("feat-09: the email of a deleted account becomes free again")
    void emailOfADeletedAccountBecomesFreeAgain() throws Exception {
        String email = uniqueEmail();
        long lea = createStudent(email);

        mockMvc.perform(admin(delete(account(lea))))
                .andExpect(status().isNoContent());
        afterWrite();

        mockMvc.perform(admin(post("/api/v1/users"))
                        .content("""
                                {"role": "user", "firstName": "Léa", "lastName": "Moreau", "email": "%s",
                                 "keyStage": "ks_2"}
                                """.formatted(email)))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("feat-09: \"Delete\" is only offered for an account that has never been used (never used)")
    void neverUsedAccountIsDeletable() throws Exception {
        String email = uniqueEmail();
        createStudent(email);
        afterWrite();

        assertThat(deletableInTheList(email)).isTrue();
    }

    @Test
    @DisplayName("feat-09: \"Delete\" is only offered for an account that has never been used (signed in once)")
    void accountThatSignedInIsNotDeletable() throws Exception {
        String email = uniqueEmail();
        markSignedIn(createStudent(email));

        assertThat(deletableInTheList(email)).isFalse();
    }

    @Test
    @DisplayName("feat-09: \"Delete\" is only offered for an account that has never been used (returned loan)")
    void accountWithAReturnedLoanIsNotDeletable() throws Exception {
        String email = uniqueEmail();
        long clara = createStudent(email);
        giveBack(borrow(clara, createBook().copyId()));

        assertThat(deletableInTheList(email)).isFalse();
    }

    @Test
    @DisplayName("feat-09: \"Delete\" is only offered for an account that has never been used (expired hold)")
    void accountWithAnExpiredHoldIsNotDeletable() throws Exception {
        String email = uniqueEmail();
        long daniel = createStudent(email);
        insertHold(createBook().bookId(), daniel, "expired");
        afterWrite();

        assertThat(deletableInTheList(email)).isFalse();
    }

    @Test
    @DisplayName("feat-09: the API refuses to delete an account that has been used (signed in once)")
    void apiRefusesToDeleteAnAccountThatSignedIn() throws Exception {
        long account = createStudent(uniqueEmail());
        markSignedIn(account);

        expectUsedAccountRefusal(account);
    }

    @Test
    @DisplayName("feat-09: the API refuses to delete an account that has been used (loan in progress)")
    void apiRefusesToDeleteAnAccountWithALoanInProgress() throws Exception {
        long account = createStudent(uniqueEmail());
        borrow(account, createBook().copyId());

        expectUsedAccountRefusal(account);
    }

    @Test
    @DisplayName("feat-09: the API refuses to delete an account that has been used (returned loan)")
    void apiRefusesToDeleteAnAccountWithAReturnedLoan() throws Exception {
        long account = createStudent(uniqueEmail());
        giveBack(borrow(account, createBook().copyId()));

        expectUsedAccountRefusal(account);
    }

    @Test
    @DisplayName("feat-09: the API refuses to delete an account that has been used (pending hold)")
    void apiRefusesToDeleteAnAccountWithAPendingHold() throws Exception {
        long account = createStudent(uniqueEmail());
        insertHold(createBook().bookId(), account, "pending");
        afterWrite();

        expectUsedAccountRefusal(account);
    }

    @Test
    @DisplayName("feat-09: the API refuses to delete an account that has been used (expired hold)")
    void apiRefusesToDeleteAnAccountWithAnExpiredHold() throws Exception {
        long account = createStudent(uniqueEmail());
        insertHold(createBook().bookId(), account, "expired");
        afterWrite();

        expectUsedAccountRefusal(account);
    }

    @Test
    @DisplayName("feat-09: the API refuses to delete an account that has been used (notification)")
    void apiRefusesToDeleteAnAccountWithANotification() throws Exception {
        long account = createStudent(uniqueEmail());
        jdbcTemplate.update("INSERT INTO notification (user_id, type) VALUES (?, 'hold_ready')", account);
        afterWrite();

        expectUsedAccountRefusal(account);
    }

    @Test
    @DisplayName("feat-09: the administrator cannot delete their own account")
    void administratorCannotDeleteTheirOwnAccount() throws Exception {
        String email = uniqueEmail();
        long id = jdbcTemplate.queryForObject(
                "INSERT INTO users (first_name, last_name, email, role) VALUES ('Alice', 'Martin', ?, 'admin') "
                        + "RETURNING id",
                Long.class, email);
        User account = new User();
        account.setId(id);
        account.setEmail(email);
        account.setRole(Role.admin);

        JsonNode error = json(delete(account(id))
                .with(user(new AuthenticatedUser(account, "$2a$10$irrelevant")))
                .with(csrf()), 403);

        assertThat(error.get("message").asText()).isEqualTo(OWN_ACCOUNT);
        afterWrite();
        assertThat(exists(id)).isTrue();
    }

    @Test
    @DisplayName("feat-09: deleting an unknown account is not found")
    void unknownAccount() throws Exception {
        mockMvc.perform(admin(delete(account(ABSENT_ID))))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("feat-09: only the administrator deletes (LIBRARIAN)")
    void librarianCannotDelete() throws Exception {
        long lea = createStudent(uniqueEmail());

        mockMvc.perform(as(delete(account(lea)), LIBRARIAN, "LIBRARIAN"))
                .andExpect(status().isForbidden());

        afterWrite();
        assertThat(exists(lea)).isTrue();
    }

    @Test
    @DisplayName("feat-09: only the administrator deletes (USER)")
    void studentCannotDelete() throws Exception {
        long lea = createStudent(uniqueEmail());

        mockMvc.perform(as(delete(account(lea)), STUDENT, "USER"))
                .andExpect(status().isForbidden());

        afterWrite();
        assertThat(exists(lea)).isTrue();
    }

    private void expectUsedAccountRefusal(long userId) throws Exception {
        Map<String, Object> before = footprint(userId);

        JsonNode error = json(admin(delete(account(userId))), 409);

        assertThat(error.get("message").asText()).isEqualTo(ACCOUNT_USED);
        afterWrite();
        assertThat(exists(userId)).isTrue();
        assertThat(footprint(userId)).isEqualTo(before);
    }

    private Map<String, Object> footprint(long userId) {
        return jdbcTemplate.queryForMap(
                "SELECT (SELECT count(*) FROM borrowing WHERE user_id = ?) AS borrowings, "
                        + "(SELECT count(*) FROM hold WHERE user_id = ?) AS holds, "
                        + "(SELECT count(*) FROM notification WHERE user_id = ?) AS notifications",
                userId, userId, userId);
    }

    private boolean deletableInTheList(String email) throws Exception {
        JsonNode page = json(admin(get("/api/v1/users").param("q", email).param("status", "all")), 200);
        assertThat(page.get("data")).hasSize(1);
        JsonNode deletable = page.get("data").get(0).get("deletable");
        assertThat(deletable).as("deletable").isNotNull();
        assertThat(deletable.isBoolean()).as("deletable is a boolean").isTrue();
        return deletable.asBoolean();
    }

    private static String account(long userId) {
        return "/api/v1/users/" + userId;
    }

    private static String uniqueEmail() {
        return "us06-" + UUID.randomUUID() + "@example.com";
    }

    private Book createBook() throws Exception {
        String suffix = UUID.randomUUID().toString();
        JsonNode created = json(admin(post("/api/v1/books"))
                .content("""
                        {"title": "US06 delete %s", "isFiction": true, "genres": ["US06 Genre %s"],
                         "authors": ["US06 Author %s"], "libraryId": %d, "sectionName": "Fiction"}
                        """.formatted(suffix, suffix, suffix, preschoolId())), 201);
        afterWrite();
        return new Book(created.get("bookId").asLong(), created.get("copyId").asLong());
    }

    private long createStudent(String email) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (first_name, last_name, email) VALUES (?, ?, ?) RETURNING id",
                Long.class, "Del" + UUID.randomUUID().toString().substring(0, 8), "Moreau", email);
    }

    private void markSignedIn(long userId) {
        entityManager.flush();
        jdbcTemplate.update("UPDATE users SET last_login = now() WHERE id = ?", userId);
        entityManager.clear();
    }

    private long borrow(long userId, long copyId) throws Exception {
        long id = json(admin(post("/api/v1/borrowings"))
                .content("{\"userId\": %d, \"copyId\": %d}".formatted(userId, copyId)), 201)
                .get("id").asLong();
        afterWrite();
        return id;
    }

    private void giveBack(long borrowingId) throws Exception {
        json(admin(post("/api/v1/borrowings/" + borrowingId + "/return")), 200);
        afterWrite();
    }

    private long insertHold(long bookId, long userId, String status) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO hold (book_id, library_id, user_id, status, created_date) "
                        + "VALUES (?, ?, ?, ?::hold_status, now() - interval '1 hour') RETURNING id",
                Long.class, bookId, preschoolId(), userId, status);
    }

    private void afterWrite() {
        entityManager.flush();
        entityManager.clear();
    }

    private boolean exists(long userId) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM users WHERE id = ?", Long.class, userId) == 1;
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
