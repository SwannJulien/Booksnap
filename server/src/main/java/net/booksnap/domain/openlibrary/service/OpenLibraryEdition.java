package net.booksnap.domain.openlibrary.service;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One entry of the Books API's {@code jscmd=data} answer, reduced to what the book form
 * fills in.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OpenLibraryEdition(
        String title,
        List<Named> authors,
        @JsonProperty("publish_date") String publishDate,
        List<Named> publishers,
        Identifiers identifiers,
        @JsonProperty("number_of_pages") Integer numberOfPages,
        Cover cover) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Named(String name) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Identifiers(
            @JsonProperty("isbn_10") List<String> isbn10,
            @JsonProperty("isbn_13") List<String> isbn13) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Cover(String medium) {
    }
}
