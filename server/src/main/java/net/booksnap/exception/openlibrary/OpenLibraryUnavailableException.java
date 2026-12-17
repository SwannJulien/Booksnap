package net.booksnap.exception.openlibrary;

public class OpenLibraryUnavailableException extends RuntimeException {
    public OpenLibraryUnavailableException(Throwable cause) {
        super("Open Library could not be reached", cause);
    }
}
