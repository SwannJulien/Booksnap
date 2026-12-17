package net.booksnap.domain.openlibrary.service;

import java.util.Optional;

import net.booksnap.domain.cover.service.CoverService;
import net.booksnap.domain.openlibrary.Isbn;
import org.springframework.stereotype.Service;

@Service
public class OpenLibraryCoverImporter {

    private final OpenLibraryClient openLibraryClient;
    private final CoverService coverService;

    public OpenLibraryCoverImporter(OpenLibraryClient openLibraryClient, CoverService coverService) {
        this.openLibraryClient = openLibraryClient;
        this.coverService = coverService;
    }

    /**
     * Not transactional on purpose: the calls to Open Library must not hold a database
     * connection for as long as their timeout. Only the write is.
     *
     * @return whether a cover was stored; false when Open Library has none for the ISBN
     */
    public boolean importCover(String isbn) {
        Isbn.requireWellFormed(isbn);
        Optional<CoverImage> image = openLibraryClient.findByIsbn(isbn)
                .flatMap(IsbnLookupService::coverUrlOf)
                .flatMap(openLibraryClient::fetchCover);
        if (image.isEmpty()) {
            return false;
        }
        coverService.uploadCoverImage(image.get().bytes(), image.get().contentType(), isbn);
        return true;
    }
}
