package net.booksnap.domain.openlibrary;

import java.util.regex.Pattern;

import net.booksnap.exception.common.BadRequestException;

public final class Isbn {

    private static final Pattern WELL_FORMED = Pattern.compile("\\d{13}|\\d{9}[\\dX]");

    private Isbn() {
    }

    /**
     * Checked in code rather than by a constraint annotation on the parameter: a violated
     * parameter constraint surfaces as a 500, and the ISBN must be refused before any call
     * to Open Library.
     */
    public static String requireWellFormed(String isbn) {
        if (isbn == null || !WELL_FORMED.matcher(isbn).matches()) {
            throw new BadRequestException("ISBN must be 10 or 13 digits");
        }
        return isbn;
    }
}
