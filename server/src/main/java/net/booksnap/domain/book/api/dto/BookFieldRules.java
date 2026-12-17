package net.booksnap.domain.book.api.dto;

public final class BookFieldRules {

    public static final int MAX_LENGTH = 255;
    public static final String TITLE_TOO_LONG = "Title must be at most 255 characters.";
    public static final String PUBLISHER_TOO_LONG = "Publisher must be at most 255 characters.";
    public static final String SECTION_NAME_TOO_LONG = "Section name must be at most 255 characters.";
    public static final String AUTHOR_NAME_TOO_LONG = "Author names must be at most 255 characters.";
    public static final String GENRE_NAME_TOO_LONG = "Genre names must be at most 255 characters.";

    private BookFieldRules() {
    }
}
