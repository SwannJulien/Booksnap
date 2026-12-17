package net.booksnap.domain.openlibrary.api.dto;

import java.util.List;

/**
 * {@code coverPreview} is a data URL, so the browser shows the cover without ever
 * contacting Open Library itself (docs/adr/0013).
 */
public record IsbnLookupResponse(
        String title,
        List<String> authors,
        String publishDate,
        String publisher,
        String isbn10,
        String isbn13,
        Integer numberOfPages,
        String coverPreview) {
}
