package net.booksnap.domain.book.api.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import net.booksnap.domain.book.KeyStage;

import java.util.Set;

import static net.booksnap.domain.book.api.dto.BookFieldRules.AUTHOR_NAME_TOO_LONG;
import static net.booksnap.domain.book.api.dto.BookFieldRules.GENRE_NAME_TOO_LONG;
import static net.booksnap.domain.book.api.dto.BookFieldRules.MAX_LENGTH;
import static net.booksnap.domain.book.api.dto.BookFieldRules.PUBLISHER_TOO_LONG;
import static net.booksnap.domain.book.api.dto.BookFieldRules.SECTION_NAME_TOO_LONG;
import static net.booksnap.domain.book.api.dto.BookFieldRules.TITLE_TOO_LONG;

public record CreateBookRequest (

    @NotNull(message = "The book title is required")
    @Size(max = MAX_LENGTH, message = TITLE_TOO_LONG)
    String title,

    @Size(min = 10, max = 10, message = "Isbn10 must be 10 characters long")
    String isbn10,

    @Size(min = 13, max = 13, message = "Isbn13 must be 13 characters long")
    String isbn13,

    String publishingYear,

    @Size(max = MAX_LENGTH, message = PUBLISHER_TOO_LONG)
    String publisher,

    Integer numberOfPages,

    KeyStage yearRecommendation,

    @NotNull(message = "The book genre fiction/no fiction is required")
    Boolean isFiction,

    String codeDewey,

    Set<@Size(max = MAX_LENGTH, message = GENRE_NAME_TOO_LONG) String> genres,

    Set<@Size(max = MAX_LENGTH, message = AUTHOR_NAME_TOO_LONG) String> authors,

    @NotNull(message = "Library ID is required")
    Long libraryId,

    @NotNull(message = "Section name is required")
    @Size(max = MAX_LENGTH, message = SECTION_NAME_TOO_LONG)
    String sectionName
) {}