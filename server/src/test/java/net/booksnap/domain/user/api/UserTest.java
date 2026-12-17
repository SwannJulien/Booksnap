package net.booksnap.domain.user.api;

import com.jayway.jsonpath.JsonPath;
import net.booksnap.domain.auth.service.AuthenticatedUser;
import net.booksnap.domain.user.Role;
import net.booksnap.domain.user.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <p><strong>Needs the development database up</strong> ({@code docker compose up -d db}).
 *
 * <p>{@code @Transactional} so the inserted accounts roll back. The development database holds
 * accounts of its own, whose roles are not assumed: every lookup that counts rows searches for
 * the email of the account the test inserted.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ExtendWith(OutputCaptureExtension.class)
class UserTest {

    private static final String USERS = "/api/v1/users";
    private static final String PROBE_EMAIL = "us01.probe@booksnap.test";
    private static final String NEW_EMAIL = "us02.lea.moreau@booksnap.test";
    private static final String TAKEN_EMAIL_MESSAGE = "An account already uses this email.";
    private static final String INCOMPLETE_FIRST_NAME = "Us02Incomplete";
    private static final String ABSENT_ID = "999999999";
    private static final String EDITED_EMAIL = "us03.edited@booksnap.test";
    private static final String OTHER_EMAIL = "us03.other@booksnap.test";
    private static final String STAFF_EMAIL = "us03.staff@booksnap.test";
    private static final String ROLE_EMAIL = "us04.account@booksnap.test";
    private static final String OWN_ROLE_MESSAGE = "You cannot change your own role.";
    private static final String HOUSE_TOO_LONG = "House must be at most 255 characters.";
    private static final String EMAIL_TOO_LONG = "Email must be at most 254 characters.";
    private static final String PARENT_EMAIL_TOO_LONG = "Parent email must be at most 254 characters.";
    private static final String STUDENT_RECORD =
            "Clara|Dupont|%s|ks_1|Picasso|us03.parent.original@booksnap.test|female";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @ParameterizedTest(name = "{displayName} [{0}]")
    @CsvSource({"ADMIN, 200", "LIBRARIAN, 403", "USER, 403"})
    @DisplayName("feat-09: only the administrator reads the accounts list through the API")
    void onlyTheAdministratorReadsTheList(String role, int expectedStatus) throws Exception {
        mockMvc.perform(get(USERS).with(user("test@booksnap.net").roles(role)))
                .andExpect(status().is(expectedStatus));
    }

    @Test
    @DisplayName("feat-09: reading without a session is refused")
    void refusesTheListWithoutASession() throws Exception {
        mockMvc.perform(get(USERS))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("feat-09: response shape")
    void responseShape() throws Exception {
        insertProbe("true");

        mockMvc.perform(get(USERS).with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data[0].id").isNumber())
                .andExpect(jsonPath("$.data[0].firstName").exists())
                .andExpect(jsonPath("$.data[0].lastName").exists())
                .andExpect(jsonPath("$.data[0].email").isString())
                .andExpect(jsonPath("$.data[0].role").isString())
                .andExpect(jsonPath("$.data[0].active").isBoolean())
                .andExpect(jsonPath("$.page.size").value(10))
                .andExpect(jsonPath("$.page.page").value(1))
                .andExpect(jsonPath("$.page.totalElements").isNumber())
                .andExpect(jsonPath("$.page.totalPages").isNumber());

        mockMvc.perform(get(USERS).param("q", PROBE_EMAIL).with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].firstName").value("Probe"))
                .andExpect(jsonPath("$.data[0].lastName").value("Account"))
                .andExpect(jsonPath("$.data[0].email").value(PROBE_EMAIL))
                .andExpect(jsonPath("$.data[0].role").value("user"))
                .andExpect(jsonPath("$.data[0].active").value(true))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.page.totalPages").value(1));
    }

    @ParameterizedTest(name = "{displayName} [{0}={1}]")
    @CsvSource({"role, superuser", "status, disabled"})
    @DisplayName("feat-09: unknown role or status is a bad request")
    void unknownRoleOrStatusIsABadRequest(String parameter, String value) throws Exception {
        mockMvc.perform(get(USERS).param(parameter, value).with(admin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").isString())
                .andExpect(jsonPath("$.path").value(USERS));
    }

    @Test
    @DisplayName("feat-09: an account with a null is_active is deactivated")
    void nullIsActiveIsDeactivated() throws Exception {
        insertProbe("NULL");

        mockMvc.perform(get(USERS).param("q", PROBE_EMAIL).param("status", "deactivated").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].email").value(PROBE_EMAIL))
                .andExpect(jsonPath("$.data[0].active").value(false));

        mockMvc.perform(get(USERS).param("q", PROBE_EMAIL).param("status", "active").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));

        mockMvc.perform(get(USERS).param("q", PROBE_EMAIL).param("status", "all").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));
    }

    @Test
    @DisplayName("feat-09: search ignores case on the email")
    void searchIgnoresCaseOnTheEmail() throws Exception {
        insertProbe("true");

        mockMvc.perform(get(USERS).param("q", PROBE_EMAIL.toUpperCase()).with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].email").value(PROBE_EMAIL));
    }

    @Test
    @DisplayName("feat-09: the student's information is saved")
    void studentInformationIsSaved() throws Exception {
        String created = create(admin(), """
                {"role": "user", "firstName": "Léa", "lastName": "Moreau", "email": "%s",
                 "keyStage": "ks_2", "house": "Goya", "parentEmail": "us02.parent@booksnap.test", "sex": "female"}
                """.formatted(NEW_EMAIL))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id").toString();

        mockMvc.perform(get(USERS + "/" + id).with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Léa"))
                .andExpect(jsonPath("$.lastName").value("Moreau"))
                .andExpect(jsonPath("$.email").value(NEW_EMAIL))
                .andExpect(jsonPath("$.keyStage").value("ks_2"))
                .andExpect(jsonPath("$.house").value("Goya"))
                .andExpect(jsonPath("$.parentEmail").value("us02.parent@booksnap.test"))
                .andExpect(jsonPath("$.sex").value("female"))
                .andExpect(jsonPath("$.role").value("user"))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    @DisplayName("feat-09: the API refuses a sex outside the list")
    void refusesASexOutsideTheList() throws Exception {
        create(admin(), """
                {"role": "user", "firstName": "Léa", "lastName": "Moreau", "email": "%s",
                 "keyStage": "ks_2", "sex": "unknown"}
                """.formatted(NEW_EMAIL))
                .andExpect(status().isBadRequest());

        assertThat(countAccounts(NEW_EMAIL)).isZero();
    }

    @Test
    @DisplayName("feat-09: the temporary password is never read back")
    void temporaryPasswordIsNeverReadBack() throws Exception {
        String created = create(admin(), staffBody("librarian", NEW_EMAIL))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String temporaryPassword = JsonPath.read(created, "$.temporaryPassword");
        String id = JsonPath.read(created, "$.id").toString();

        String list = mockMvc.perform(get(USERS).param("q", NEW_EMAIL).param("status", "all").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andReturn().getResponse().getContentAsString();
        String single = mockMvc.perform(get(USERS + "/" + id).with(admin()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        for (String body : List.of(list, single)) {
            assertThat(body).doesNotContain(temporaryPassword);
            assertThat(body.toLowerCase()).doesNotContain("temporarypassword").doesNotContain("hash");
            assertThat(body).doesNotContain("$2");
        }
    }

    @Test
    @DisplayName("feat-09: a created student does not receive a temporary password (API response)")
    void createdStudentReceivesNoTemporaryPassword() throws Exception {
        create(admin(), """
                {"role": "user", "firstName": "Léa", "lastName": "Moreau", "email": "%s", "keyStage": "ks_2"}
                """.formatted(NEW_EMAIL))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.temporaryPassword").doesNotExist());

        assertThat(identityCount(NEW_EMAIL)).isZero();
    }

    @Test
    @DisplayName("feat-09: the API refuses an email already in use")
    void refusesAnEmailAlreadyInUse() throws Exception {
        String taken = "us02.clara.dupont@booksnap.test";
        jdbcTemplate.update(
                "INSERT INTO users (first_name, last_name, email) VALUES ('Clara', 'Dupont', ?)", taken);

        create(admin(), """
                {"role": "user", "firstName": "Clara", "lastName": "Other", "email": "%s", "keyStage": "ks_1"}
                """.formatted(taken.toUpperCase()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value(TAKEN_EMAIL_MESSAGE));

        assertThat(countAccounts(taken)).isEqualTo(1);
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @MethodSource("incompleteAccounts")
    @DisplayName("feat-09: the API refuses an incomplete account")
    void refusesAnIncompleteAccount(String caseName, String body) throws Exception {
        create(admin(), body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").isString())
                .andExpect(jsonPath("$.path").value(USERS));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM users WHERE first_name = ?", Integer.class, INCOMPLETE_FIRST_NAME)).isZero();
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = {"firstName", "lastName"})
    @DisplayName("a name longer than 255 characters is refused")
    void refusesANameLongerThan255Characters(String field) throws Exception {
        String body = nameBody(field, "a".repeat(256));

        create(admin(), body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.path").value(USERS));

        assertThat(countAccounts(NEW_EMAIL)).isZero();
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = {"firstName", "lastName"})
    @DisplayName("a name of exactly 255 characters is accepted")
    void acceptsANameOf255Characters(String field) throws Exception {
        create(admin(), nameBody(field, "a".repeat(255)))
                .andExpect(status().isCreated());

        assertThat(countAccounts(NEW_EMAIL)).isEqualTo(1);
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = {"LIBRARIAN", "USER"})
    @DisplayName("feat-09: only the administrator creates an account")
    void onlyTheAdministratorCreatesAnAccount(String role) throws Exception {
        create(user("test@booksnap.net").roles(role), staffBody("librarian", NEW_EMAIL))
                .andExpect(status().isForbidden());

        assertThat(countAccounts(NEW_EMAIL)).isZero();
    }

    @Test
    @DisplayName("feat-09: reading an account that does not exist")
    void readingAnAbsentAccount() throws Exception {
        mockMvc.perform(get(USERS + "/" + ABSENT_ID).with(admin()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").isString())
                .andExpect(jsonPath("$.path").value(USERS + "/" + ABSENT_ID));
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = {"LIBRARIAN", "USER"})
    @DisplayName("feat-09: only the administrator reads an account")
    void onlyTheAdministratorReadsAnAccount(String role) throws Exception {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO users (first_name, last_name, email) VALUES ('Léa', 'Moreau', ?) RETURNING id",
                Long.class, NEW_EMAIL);

        mockMvc.perform(get(USERS + "/" + id).with(user("test@booksnap.net").roles(role)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("feat-09: the author of the creation is recorded")
    void theAuthorOfTheCreationIsRecorded() throws Exception {
        create(user("alice.martin@example.com").roles("ADMIN"), staffBody("librarian", NEW_EMAIL))
                .andExpect(status().isCreated());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT created_by FROM users WHERE email = ?", String.class, NEW_EMAIL))
                .isEqualTo("alice.martin@example.com");
    }

    @Test
    @DisplayName("feat-09: the suggested houses are distinct ignoring case, and never empty")
    void suggestedHousesAreDistinctAndNonEmpty() throws Exception {
        insertStudentInHouse("us02.house.a@booksnap.test", "us02-house");
        insertStudentInHouse("us02.house.b@booksnap.test", "US02-HOUSE");
        insertStudentInHouse("us02.house.c@booksnap.test", "   ");

        String body = mockMvc.perform(get(USERS + "/houses").with(admin()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> houses = JsonPath.read(body, "$");

        assertThat(houses.stream().filter(house -> house.equalsIgnoreCase("us02-house"))).hasSize(1);
        assertThat(houses).noneMatch(String::isBlank);
    }

    @Test
    @DisplayName("feat-09: the temporary password is stored hashed in a local identity")
    void temporaryPasswordIsStoredHashedInALocalIdentity() throws Exception {
        String created = create(admin(), staffBody("librarian", NEW_EMAIL))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String temporaryPassword = JsonPath.read(created, "$.temporaryPassword");

        Map<String, Object> identity = jdbcTemplate.queryForMap(
                "SELECT provider::text AS provider, subject, password_hash FROM auth_identity "
                        + "WHERE user_id = (SELECT id FROM users WHERE email = ?)", NEW_EMAIL);

        assertThat(identity.get("provider")).isEqualTo("local");
        assertThat(identity.get("subject")).isNull();
        assertThat((String) identity.get("password_hash")).startsWith("$2");
        assertThat(passwordEncoder.matches(temporaryPassword, (String) identity.get("password_hash"))).isTrue();
    }

    @Test
    @DisplayName("feat-09: the temporary password appears in no log")
    void temporaryPasswordAppearsInNoLog(CapturedOutput output) throws Exception {
        String created = create(admin(), staffBody("admin", NEW_EMAIL))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String temporaryPassword = JsonPath.read(created, "$.temporaryPassword");

        assertThat(output.getAll()).doesNotContain(temporaryPassword);
    }

    @Test
    @DisplayName("feat-09: editing an unknown account is not found")
    void editingAnAbsentAccount() throws Exception {
        update(admin(), ABSENT_ID, studentBody(EDITED_EMAIL))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").isString())
                .andExpect(jsonPath("$.path").value(USERS + "/" + ABSENT_ID));
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = {"LIBRARIAN", "USER"})
    @DisplayName("feat-09: only the administrator edits an account")
    void onlyTheAdministratorEditsAnAccount(String role) throws Exception {
        String id = insertStudent(EDITED_EMAIL);

        update(user("test@booksnap.net").roles(role), id, studentBody(EDITED_EMAIL))
                .andExpect(status().isForbidden());

        assertThat(accountRecord(id)).isEqualTo(STUDENT_RECORD.formatted(EDITED_EMAIL));
    }

    @Test
    @DisplayName("feat-09: the updated account is returned and a role sent is ignored")
    void theUpdatedAccountIsReturnedAndTheRoleIsIgnored() throws Exception {
        String id = insertStudent(EDITED_EMAIL);

        update(admin(), id, """
                {"role": "admin", "firstName": "Clara", "lastName": "Dupond", "email": "%s", "keyStage": "ks_2",
                 "house": "Goya", "parentEmail": "us03.parent@booksnap.test", "sex": "female"}
                """.formatted(EDITED_EMAIL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(Long.parseLong(id)))
                .andExpect(jsonPath("$.firstName").value("Clara"))
                .andExpect(jsonPath("$.lastName").value("Dupond"))
                .andExpect(jsonPath("$.email").value(EDITED_EMAIL))
                .andExpect(jsonPath("$.role").value("user"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.keyStage").value("ks_2"))
                .andExpect(jsonPath("$.house").value("Goya"))
                .andExpect(jsonPath("$.parentEmail").value("us03.parent@booksnap.test"))
                .andExpect(jsonPath("$.sex").value("female"));

        mockMvc.perform(get(USERS + "/" + id).with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastName").value("Dupond"))
                .andExpect(jsonPath("$.keyStage").value("ks_2"))
                .andExpect(jsonPath("$.role").value("user"));
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @MethodSource("invalidUpdates")
    @DisplayName("feat-09: the API refuses an invalid update")
    void refusesAnInvalidUpdate(String caseName, String body) throws Exception {
        String id = insertStudent(EDITED_EMAIL);

        update(admin(), id, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").isString())
                .andExpect(jsonPath("$.path").value(USERS + "/" + id));

        assertThat(accountRecord(id)).isEqualTo(STUDENT_RECORD.formatted(EDITED_EMAIL));
    }

    @Test
    @DisplayName("feat-09: an email used by another account is refused whatever the case, but not one's own")
    void emailUniquenessExcludesTheAccountItself() throws Exception {
        String id = insertStudent(EDITED_EMAIL);
        insertStudent(OTHER_EMAIL);

        update(admin(), id, studentBody(OTHER_EMAIL.toUpperCase()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value(TAKEN_EMAIL_MESSAGE));

        assertThat(accountRecord(id)).isEqualTo(STUDENT_RECORD.formatted(EDITED_EMAIL));

        update(admin(), id, studentBody(EDITED_EMAIL.toUpperCase()))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("feat-09: the student fields sent for a staff member are ignored")
    void studentFieldsAreIgnoredForStaff() throws Exception {
        jdbcTemplate.update(
                "INSERT INTO users (first_name, last_name, email, role, key_stage, house) "
                        + "VALUES ('Paul', 'Girard', ?, 'librarian', 'ks_3', 'Us03House')", STAFF_EMAIL);
        String id = idOf(STAFF_EMAIL);

        update(admin(), id, """
                {"firstName": "Paul", "lastName": "Girard", "email": "%s", "house": "Other"}
                """.formatted(STAFF_EMAIL))
                .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForMap(
                "SELECT key_stage::text AS key_stage, house FROM users WHERE id = ?", Long.valueOf(id)))
                .containsEntry("key_stage", "ks_3")
                .containsEntry("house", "Us03House");
    }

    @Test
    @DisplayName("feat-09: the key stage is required for a student only")
    void keyStageIsRequiredForAStudentOnly() throws Exception {
        String id = insertStudent(EDITED_EMAIL);

        update(admin(), id, """
                {"firstName": "Clara", "lastName": "Dupont", "email": "%s"}
                """.formatted(EDITED_EMAIL))
                .andExpect(status().isBadRequest());

        assertThat(accountRecord(id)).isEqualTo(STUDENT_RECORD.formatted(EDITED_EMAIL));
    }

    @Test
    @DisplayName("feat-09: the API refuses to demote to student without a key stage")
    void refusesDemotionToStudentWithoutAKeyStage() throws Exception {
        String id = insertAccount(ROLE_EMAIL, "librarian");

        changeRole(admin(), id, "{\"role\": \"user\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").isString());

        assertThat(roleOf(id)).isEqualTo("librarian");
    }

    @Test
    @DisplayName("feat-09: the student information comes back with the role")
    void studentInformationComesBackWithTheRole() throws Exception {
        String id = insertStudent(ROLE_EMAIL);

        changeRole(admin(), id, "{\"role\": \"librarian\"}")
                .andExpect(status().isOk());
        changeRole(admin(), id, "{\"role\": \"user\"}")
                .andExpect(status().isOk());

        assertThat(accountRecord(id)).isEqualTo(STUDENT_RECORD.formatted(ROLE_EMAIL));
    }

    @Test
    @DisplayName("feat-09: an unknown role or an unknown account [superuser]")
    void anUnknownRoleIsABadRequest() throws Exception {
        String id = insertStudent(ROLE_EMAIL);

        changeRole(admin(), id, "{\"role\": \"superuser\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").isString())
                .andExpect(jsonPath("$.path").value(USERS + "/" + id + "/role"));

        assertThat(roleOf(id)).isEqualTo("user");
    }

    @Test
    @DisplayName("feat-09: an unknown role or an unknown account [absent]")
    void anUnknownAccountIsNotFound() throws Exception {
        changeRole(admin(), ABSENT_ID, "{\"role\": \"librarian\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").isString())
                .andExpect(jsonPath("$.path").value(USERS + "/" + ABSENT_ID + "/role"));
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = {"LIBRARIAN", "USER"})
    @DisplayName("feat-09: only the administrator changes a role")
    void onlyTheAdministratorChangesARole(String role) throws Exception {
        String id = insertStudent(ROLE_EMAIL);

        changeRole(user("test@booksnap.net").roles(role), id, "{\"role\": \"admin\"}")
                .andExpect(status().isForbidden());

        assertThat(roleOf(id)).isEqualTo("user");
    }

    @Test
    @DisplayName("feat-09: an administrator cannot change their own role (API)")
    void anAdministratorCannotChangeTheirOwnRole() throws Exception {
        String id = insertAccount(ROLE_EMAIL, "admin");
        User account = new User();
        account.setId(Long.valueOf(id));
        account.setEmail(ROLE_EMAIL);
        account.setRole(Role.admin);

        changeRole(user(new AuthenticatedUser(account, "$2a$10$irrelevant")), id, "{\"role\": \"librarian\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value(OWN_ROLE_MESSAGE));

        assertThat(roleOf(id)).isEqualTo("admin");
    }

    @Test
    @DisplayName("feat-09: the list says whether an account has a password and never exposes the hash")
    void theListSaysWhetherAnAccountHasAPasswordWithoutExposingTheHash() throws Exception {
        String withPassword = "us04.with.password@booksnap.test";
        String withoutPassword = "us04.without.password@booksnap.test";
        String hash = passwordEncoder.encode("us04-password-123");
        String idWithPassword = insertAccount(withPassword, "librarian");
        insertAccount(withoutPassword, "librarian");
        jdbcTemplate.update(
                "INSERT INTO auth_identity (user_id, provider, password_hash) VALUES (?, 'local', ?)",
                Long.valueOf(idWithPassword), hash);

        String bodyWith = mockMvc.perform(get(USERS).param("q", withPassword).with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].hasPassword").value(true))
                .andReturn().getResponse().getContentAsString();
        String bodyWithout = mockMvc.perform(get(USERS).param("q", withoutPassword).with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].hasPassword").value(false))
                .andReturn().getResponse().getContentAsString();

        for (String body : List.of(bodyWith, bodyWithout)) {
            assertThat(body).doesNotContain("passwordHash").doesNotContain(hash).doesNotContain("$2");
        }
    }

    @Test
    @DisplayName("feat-12: a house over 255 characters is refused with its message (creation)")
    void houseOver255IsRefusedOnCreation() throws Exception {
        String email = validEmail(40);

        create(admin(), """
                {"role": "user", "firstName": "Clara", "lastName": "Dupont", "email": "%s", "keyStage": "ks_1",
                 "house": "%s"}
                """.formatted(email, letters(256)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(HOUSE_TOO_LONG));

        assertThat(countAccounts(email)).isZero();
    }

    @Test
    @DisplayName("feat-12: a house over 255 characters is refused with its message (update)")
    void houseOver255IsRefusedOnUpdate() throws Exception {
        String id = insertStudent(EDITED_EMAIL);
        String before = accountRecord(id);

        update(admin(), id, """
                {"firstName": "Clara", "lastName": "Dupond", "email": "%s", "keyStage": "ks_2", "house": "%s"}
                """.formatted(EDITED_EMAIL, letters(256)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(HOUSE_TOO_LONG));

        assertThat(accountRecord(id)).isEqualTo(before);
    }

    @Test
    @DisplayName("feat-12: an email over 254 characters is refused with its message (creation)")
    void emailOver254IsRefusedOnCreation() throws Exception {
        String email = validEmail(255);

        create(admin(), staffBody("librarian", email))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(EMAIL_TOO_LONG));

        assertThat(countAccounts(email)).isZero();
    }

    @Test
    @DisplayName("feat-12: an email over 254 characters is refused with its message (update)")
    void emailOver254IsRefusedOnUpdate() throws Exception {
        String id = insertStudent(EDITED_EMAIL);
        String before = accountRecord(id);

        update(admin(), id, studentBody(validEmail(255)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(EMAIL_TOO_LONG));

        assertThat(accountRecord(id)).isEqualTo(before);
    }

    @Test
    @DisplayName("feat-12: an email of 254 characters is accepted")
    void emailOf254IsAccepted() throws Exception {
        String email = validEmail(254);

        String created = create(admin(), staffBody("librarian", email))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andReturn().getResponse().getContentAsString();
        Long id = Long.valueOf(JsonPath.read(created, "$.id").toString());

        assertThat(jdbcTemplate.queryForObject("SELECT email::text FROM users WHERE id = ?", String.class, id))
                .isEqualTo(email);
    }

    @Test
    @DisplayName("feat-12: the length of an account email is counted before its spaces are removed")
    void emailLengthIsCountedBeforeTrimming() throws Exception {
        String email = validEmail(254);

        create(admin(), staffBody("librarian", " " + email))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(EMAIL_TOO_LONG));

        assertThat(countAccounts(email)).isZero();
    }

    @Test
    @DisplayName("feat-12: a parent email over 254 characters is refused with its message (creation)")
    void parentEmailOver254IsRefusedOnCreation() throws Exception {
        String email = validEmail(40);

        create(admin(), """
                {"role": "user", "firstName": "Clara", "lastName": "Dupont", "email": "%s", "keyStage": "ks_1",
                 "parentEmail": "%s"}
                """.formatted(email, validEmail(255)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(PARENT_EMAIL_TOO_LONG));
    }

    @Test
    @DisplayName("feat-12: a parent email over 254 characters is refused with its message (update)")
    void parentEmailOver254IsRefusedOnUpdate() throws Exception {
        String id = insertStudent(EDITED_EMAIL);

        update(admin(), id, """
                {"firstName": "Clara", "lastName": "Dupond", "email": "%s", "keyStage": "ks_2", "parentEmail": "%s"}
                """.formatted(EDITED_EMAIL, validEmail(255)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(PARENT_EMAIL_TOO_LONG));
    }

    // @Email and the domain pattern refuse a local part over 64 characters and a label over 63.
    private static String validEmail(int length) {
        if (length < 66) {
            return letters(length - "@booksnap.test".length()) + "@booksnap.test";
        }
        return letters(64) + "@" + letters(63) + "." + letters(63) + "." + letters(length - 193);
    }

    private static String letters(int length) {
        StringBuilder text = new StringBuilder();
        while (text.length() < length) {
            for (char c : UUID.randomUUID().toString().replace("-", "").toCharArray()) {
                text.append(Character.isDigit(c) ? (char) ('g' + (c - '0')) : c);
            }
        }
        return text.substring(0, length);
    }

    private ResultActions changeRole(RequestPostProcessor principal, String id, String json) throws Exception {
        return mockMvc.perform(put(USERS + "/" + id + "/role")
                .with(principal)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private String insertAccount(String email, String role) {
        jdbcTemplate.update(
                "INSERT INTO users (first_name, last_name, email, role) VALUES ('Paul', 'Girard', ?, ?::user_role)",
                email, role);
        return idOf(email);
    }

    private String roleOf(String id) {
        return jdbcTemplate.queryForObject("SELECT role::text FROM users WHERE id = ?", String.class, Long.valueOf(id));
    }

    private static Stream<Arguments> invalidUpdates() {
        return Stream.of(
                Arguments.of("without an email",
                        "{\"firstName\": \"Clara\", \"lastName\": \"Dupond\", \"keyStage\": \"ks_2\"}"),
                Arguments.of("an invalid email", studentBody("clara@")),
                Arguments.of("an invalid parent email", """
                        {"firstName": "Clara", "lastName": "Dupond", "email": "%s", "keyStage": "ks_2",
                         "parentEmail": "parent@"}
                        """.formatted(EDITED_EMAIL)),
                Arguments.of("a blank first name", """
                        {"firstName": "   ", "lastName": "Dupond", "email": "%s", "keyStage": "ks_2"}
                        """.formatted(EDITED_EMAIL)));
    }

    private ResultActions update(RequestPostProcessor principal, String id, String json) throws Exception {
        return mockMvc.perform(put(USERS + "/" + id)
                .with(principal)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private static String studentBody(String email) {
        return """
                {"firstName": "Clara", "lastName": "Dupond", "email": "%s", "keyStage": "ks_2"}
                """.formatted(email);
    }

    private String insertStudent(String email) {
        jdbcTemplate.update(
                "INSERT INTO users (first_name, last_name, email, key_stage, house, parent_email, genre) "
                        + "VALUES ('Clara', 'Dupont', ?, 'ks_1', 'Picasso', 'us03.parent.original@booksnap.test', 'female')",
                email);
        return idOf(email);
    }

    private String idOf(String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email).toString();
    }

    private String accountRecord(String id) {
        return jdbcTemplate.queryForObject(
                "SELECT first_name || '|' || last_name || '|' || email || '|' || key_stage || '|' || house "
                        + "|| '|' || parent_email || '|' || genre FROM users WHERE id = ?",
                String.class, Long.valueOf(id));
    }

    private static Stream<Arguments> incompleteAccounts() {
        String prefix = "{\"firstName\": \"" + INCOMPLETE_FIRST_NAME + "\", \"lastName\": \"Case\"";
        String email = ", \"email\": \"us02.incomplete@booksnap.test\"";
        return Stream.of(
                Arguments.of("without an email", prefix + ", \"role\": \"librarian\"}"),
                Arguments.of("role user without a key stage", prefix + email + ", \"role\": \"user\"}"),
                Arguments.of("role superuser", prefix + email + ", \"role\": \"superuser\"}"),
                Arguments.of("an invalid parent email", prefix + email
                        + ", \"role\": \"user\", \"keyStage\": \"ks_1\", \"parentEmail\": \"parent@\"}"));
    }

    private ResultActions create(RequestPostProcessor principal, String json) throws Exception {
        return mockMvc.perform(post(USERS)
                .with(principal)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private static String staffBody(String role, String email) {
        return """
                {"role": "%s", "firstName": "Paul", "lastName": "Girard", "email": "%s"}
                """.formatted(role, email);
    }

    private static String nameBody(String field, String value) {
        String firstName = field.equals("firstName") ? value : "Paul";
        String lastName = field.equals("lastName") ? value : "Girard";
        return """
                {"role": "librarian", "firstName": "%s", "lastName": "%s", "email": "%s"}
                """.formatted(firstName, lastName, NEW_EMAIL);
    }

    private int countAccounts(String email) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM users WHERE lower(email::text) = lower(?)", Integer.class, email);
    }

    private int identityCount(String email) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM auth_identity WHERE user_id IN (SELECT id FROM users WHERE email = ?)",
                Integer.class, email);
    }

    private void insertStudentInHouse(String email, String house) {
        jdbcTemplate.update(
                "INSERT INTO users (first_name, last_name, email, house) VALUES ('House', 'Probe', ?, ?)",
                email, house);
    }

    private void insertProbe(String isActive) {
        jdbcTemplate.update(
                "INSERT INTO users (first_name, last_name, email, is_active) VALUES ('Probe', 'Account', ?, " + isActive + ")",
                PROBE_EMAIL);
    }

    private static RequestPostProcessor admin() {
        return user("admin@booksnap.net").roles("ADMIN");
    }
}
