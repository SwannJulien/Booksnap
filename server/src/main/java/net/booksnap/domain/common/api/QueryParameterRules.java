package net.booksnap.domain.common.api;

import net.booksnap.exception.common.QueryParameterTooLongException;

import java.util.Collection;

// Checked in code rather than with @Size: a constraint on a request parameter has no 400 handler.
public final class QueryParameterRules {

    public static final int MAX_LENGTH = 255;
    public static final String SEARCH_TOO_LONG = "Search must be at most 255 characters.";
    public static final String GENRE_FILTERS_TOO_LONG = "Genre filters must be at most 255 characters.";
    public static final String FIELDS_TOO_LONG = "Fields must be at most 255 characters.";

    private QueryParameterRules() {
    }

    public static void requireAtMostMaxLength(String value, String message) {
        if (value != null && value.length() > MAX_LENGTH) {
            throw new QueryParameterTooLongException(message);
        }
    }

    public static void requireEachAtMostMaxLength(Collection<String> values, String message) {
        if (values != null) {
            values.forEach(value -> requireAtMostMaxLength(value, message));
        }
    }
}
