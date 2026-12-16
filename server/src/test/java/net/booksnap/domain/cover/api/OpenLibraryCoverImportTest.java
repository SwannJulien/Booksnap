package net.booksnap.domain.cover.api;

import jakarta.persistence.EntityManager;
import net.booksnap.domain.openlibrary.OpenLibraryStub;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code POST /api/v1/covers/open-library?isbn=…}: the server fetches a cover from Open
 * Library itself and stores it under the ISBN, so it knows where the image came from.
 * Open Library is the fake one in {@link OpenLibraryStub}, never the real one.
 *
 * <p><strong>Needs the development database up</strong> ({@code docker compose up -d db}).
 * {@code @Transactional}: the cover rows a test writes are rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class OpenLibraryCoverImportTest {

    private static final String LIBRARIAN = "librarian@booksnap.net";
    /** In a range no book of the development database uses, so no committed cover is in the way. */
    private static final String ISBN = "9799999000012";
    private static final int MAX_COVER_BYTES = 2_097_152;

    private static final OpenLibraryStub stub = OpenLibraryStub.start();

    @DynamicPropertySource
    static void openLibrary(DynamicPropertyRegistry registry) {
        registry.add("booksnap.open-library.url", stub::url);
        registry.add("booksnap.open-library.timeout", () -> "500ms");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @BeforeEach
    void resetOpenLibrary() {
        stub.reset();
    }

    @Test
    @DisplayName("importing stores Open Library's cover under the ISBN")
    void importStoresTheCover() throws Exception {
        byte[] cover = OpenLibraryStub.jpeg();
        stub.knows(ISBN, "Fantastic Mr. Fox", cover);

        importCover(ISBN).andExpect(status().isCreated());

        assertThat(storedCovers(ISBN)).singleElement().isEqualTo(cover);
    }

    @Test
    @DisplayName("importing replaces a cover already stored for the ISBN")
    void importReplacesAnExistingCover() throws Exception {
        jdbcTemplate.update("INSERT INTO cover (isbn, image, content_type) VALUES (?, ?, 'image/jpeg')",
                ISBN, new byte[] {1, 2, 3});
        byte[] cover = OpenLibraryStub.jpeg();
        stub.knows(ISBN, "Fantastic Mr. Fox", cover);

        importCover(ISBN).andExpect(status().isCreated());

        assertThat(storedCovers(ISBN)).singleElement().isEqualTo(cover);
    }

    @Test
    @DisplayName("importing for a book Open Library has no cover for is a 204 and stores nothing")
    void importWithoutCoverStoresNothing() throws Exception {
        stub.knows(ISBN, "Fantastic Mr. Fox", null);

        importCover(ISBN).andExpect(status().isNoContent());

        assertThat(storedCovers(ISBN)).isEmpty();
    }

    @Test
    @DisplayName("importing for an ISBN Open Library does not know is a 204 and stores nothing")
    void importForUnknownIsbnStoresNothing() throws Exception {
        importCover(ISBN).andExpect(status().isNoContent());

        assertThat(storedCovers(ISBN)).isEmpty();
    }

    @Test
    @DisplayName("importing a cover over 2 MB is a 400 and stores nothing")
    void importOfAnOversizedCoverIsRefused() throws Exception {
        stub.knows(ISBN, "Fantastic Mr. Fox", OpenLibraryStub.jpegOfSize(MAX_COVER_BYTES + 1));

        importCover(ISBN).andExpect(status().isBadRequest());

        assertThat(storedCovers(ISBN)).isEmpty();
    }

    @Test
    @DisplayName("importing while Open Library is unreachable is a 502")
    void importWhileUnreachableIsBadGateway() throws Exception {
        stub.unreachable();

        importCover(ISBN).andExpect(status().isBadGateway());

        assertThat(storedCovers(ISBN)).isEmpty();
    }

    @Test
    @DisplayName("importing without an ISBN is a 400, and Open Library is not asked")
    void importWithoutIsbnIsBadRequest() throws Exception {
        mockMvc.perform(post("/api/v1/covers/open-library").with(csrf()).with(user(LIBRARIAN).roles("LIBRARIAN")))
                .andExpect(status().isBadRequest());

        assertThat(stub.requestCount()).isZero();
    }

    private ResultActions importCover(String isbn) throws Exception {
        return mockMvc.perform(post("/api/v1/covers/open-library")
                .param("isbn", isbn)
                .with(csrf())
                .with(user(LIBRARIAN).roles("LIBRARIAN")));
    }

    private List<byte[]> storedCovers(String isbn) {
        entityManager.flush();
        return jdbcTemplate.query("SELECT image FROM cover WHERE isbn = ?",
                (row, index) -> row.getBytes("image"), isbn);
    }
}
