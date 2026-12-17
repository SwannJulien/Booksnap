package net.booksnap.domain.openlibrary.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import net.booksnap.domain.openlibrary.OpenLibraryStub;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code GET /api/v1/isbn-lookup/{isbn}}: the server, not the browser, asks Open Library
 * for a book's record and its cover, and hands the cover back as a data URL preview.
 * Open Library is the fake one in {@link OpenLibraryStub}, never the real one.
 *
 * <p><strong>Needs the development database up</strong> ({@code docker compose up -d db}).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class IsbnLookupTest {

    private static final String LIBRARIAN = "librarian@booksnap.net";
    private static final String STUDENT = "student@booksnap.net";
    private static final String ISBN = "9780140328721";
    private static final String DATA_URL_PREFIX = "data:image/jpeg;base64,";

    private static final OpenLibraryStub stub = OpenLibraryStub.start();

    @DynamicPropertySource
    static void openLibrary(DynamicPropertyRegistry registry) {
        registry.add("booksnap.open-library.url", stub::url);
        registry.add("booksnap.open-library.timeout", () -> "500ms");
    }

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void resetOpenLibrary() {
        stub.reset();
    }

    @Test
    @DisplayName("a known ISBN returns the book's details and its cover as a JPEG data URL")
    void knownIsbnReturnsDetailsAndCover() throws Exception {
        byte[] cover = OpenLibraryStub.jpeg();
        stub.knows(ISBN, "Fantastic Mr. Fox", cover);

        JsonNode body = json(lookUp(ISBN, LIBRARIAN).andExpect(status().isOk()));

        assertThat(body.path("title").asText()).isEqualTo("Fantastic Mr. Fox");
        assertThat(body.path("authors").isArray()).isTrue();
        assertThat(body.path("authors")).extracting(JsonNode::asText).containsExactly(OpenLibraryStub.AUTHOR);
        assertThat(body.path("publishDate").asText()).isEqualTo(OpenLibraryStub.PUBLISH_DATE);
        assertThat(body.path("publisher").asText()).isEqualTo(OpenLibraryStub.PUBLISHER);
        assertThat(body.path("isbn10").asText()).isEqualTo(OpenLibraryStub.isbn10Of(ISBN));
        assertThat(body.path("isbn13").asText()).isEqualTo(ISBN);
        assertThat(body.path("numberOfPages").asInt()).isEqualTo(OpenLibraryStub.NUMBER_OF_PAGES);

        String preview = body.path("coverPreview").asText();
        assertThat(preview).startsWith(DATA_URL_PREFIX);
        assertThat(Base64.getDecoder().decode(preview.substring(DATA_URL_PREFIX.length()))).isEqualTo(cover);
    }

    @Test
    @DisplayName("a known ISBN without a cover returns no cover preview")
    void knownIsbnWithoutCoverHasNoPreview() throws Exception {
        stub.knows(ISBN, "Fantastic Mr. Fox", null);

        JsonNode body = json(lookUp(ISBN, LIBRARIAN).andExpect(status().isOk()));

        assertThat(body.path("title").asText()).isEqualTo("Fantastic Mr. Fox");
        assertThat(body.has("coverPreview")).isTrue();
        assertThat(body.get("coverPreview").isNull()).isTrue();
    }

    @Test
    @DisplayName("an ISBN Open Library does not know is a 404")
    void unknownIsbnIsNotFound() throws Exception {
        lookUp(ISBN, LIBRARIAN).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("an unreachable Open Library is a 502")
    void unreachableOpenLibraryIsBadGateway() throws Exception {
        stub.unreachable();

        lookUp(ISBN, LIBRARIAN).andExpect(status().isBadGateway());
    }

    @Test
    @DisplayName("feat-12: an unreachable Open Library is announced at ISBN lookup (an Open Library too slow to answer)")
    void slowOpenLibraryTimesOut() throws Exception {
        stub.knows(ISBN, "Fantastic Mr. Fox", OpenLibraryStub.jpeg());
        stub.respondAfter(Duration.ofSeconds(5));

        long start = System.nanoTime();
        lookUp(ISBN, LIBRARIAN).andExpect(status().isBadGateway());
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

        assertThat(elapsed).isLessThan(Duration.ofSeconds(3));
    }

    @Test
    @DisplayName("a malformed ISBN is a 400, and Open Library is not asked")
    void malformedIsbnIsBadRequest() throws Exception {
        lookUp("abc", LIBRARIAN).andExpect(status().isBadRequest());

        assertThat(stub.requestCount()).isZero();
    }

    @Test
    @DisplayName("feat-12: a student cannot do an ISBN lookup")
    void studentCannotLookUp() throws Exception {
        stub.knows(ISBN, "Fantastic Mr. Fox", OpenLibraryStub.jpeg());

        mockMvc.perform(get("/api/v1/isbn-lookup/{isbn}", ISBN).with(user(STUDENT).roles("USER")))
                .andExpect(status().isForbidden());

        assertThat(stub.requestCount()).isZero();
    }

    private ResultActions lookUp(String isbn, String account) throws Exception {
        return mockMvc.perform(get("/api/v1/isbn-lookup/{isbn}", isbn).with(user(account).roles("LIBRARIAN")));
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsByteArray());
    }
}
