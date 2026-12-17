package net.booksnap.domain.openlibrary.service;

import java.net.URI;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

import lombok.extern.slf4j.Slf4j;
import net.booksnap.domain.openlibrary.Isbn;
import net.booksnap.domain.openlibrary.api.dto.IsbnLookupResponse;
import net.booksnap.exception.openlibrary.IsbnNotFoundOnOpenLibraryException;
import net.booksnap.exception.openlibrary.OpenLibraryUnavailableException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class IsbnLookupService {

    private static final String DEFAULT_COVER_TYPE = "image/jpeg";

    private final OpenLibraryClient openLibraryClient;
    private final int maxCoverBytes;

    public IsbnLookupService(OpenLibraryClient openLibraryClient,
                             @Value("${booksnap.cover.max-size-bytes:2097152}") int maxCoverBytes) {
        this.openLibraryClient = openLibraryClient;
        this.maxCoverBytes = maxCoverBytes;
    }

    public IsbnLookupResponse lookUp(String isbn) {
        Isbn.requireWellFormed(isbn);
        OpenLibraryEdition edition = openLibraryClient.findByIsbn(isbn)
                .orElseThrow(() -> new IsbnNotFoundOnOpenLibraryException(isbn));

        return new IsbnLookupResponse(
                edition.title(),
                names(edition.authors()),
                edition.publishDate(),
                names(edition.publishers()).stream().findFirst().orElse(null),
                first(edition.identifiers() == null ? null : edition.identifiers().isbn10()),
                first(edition.identifiers() == null ? null : edition.identifiers().isbn13()),
                edition.numberOfPages(),
                coverPreview(edition, isbn));
    }

    /**
     * The record is worth having without its cover: a cover that cannot be fetched or
     * stored gives no preview rather than failing the whole lookup.
     */
    private String coverPreview(OpenLibraryEdition edition, String isbn) {
        Optional<URI> coverUrl = coverUrlOf(edition);
        if (coverUrl.isEmpty()) {
            return null;
        }
        try {
            return openLibraryClient.fetchCover(coverUrl.get())
                    .filter(image -> image.bytes().length > 0 && image.bytes().length <= maxCoverBytes)
                    .map(IsbnLookupService::toDataUrl)
                    .orElse(null);
        } catch (OpenLibraryUnavailableException e) {
            log.warn("Cover preview for ISBN {} could not be fetched", isbn, e.getCause());
            return null;
        }
    }

    static Optional<URI> coverUrlOf(OpenLibraryEdition edition) {
        if (edition.cover() == null || edition.cover().medium() == null) {
            return Optional.empty();
        }
        return Optional.of(URI.create(edition.cover().medium()));
    }

    private static String toDataUrl(CoverImage image) {
        String type = image.contentType() == null ? DEFAULT_COVER_TYPE : image.contentType().split(";")[0].trim();
        return "data:" + type + ";base64," + Base64.getEncoder().encodeToString(image.bytes());
    }

    private static List<String> names(List<OpenLibraryEdition.Named> named) {
        if (named == null) {
            return List.of();
        }
        return named.stream().map(OpenLibraryEdition.Named::name).toList();
    }

    private static String first(List<String> values) {
        return values == null || values.isEmpty() ? null : values.get(0);
    }
}
