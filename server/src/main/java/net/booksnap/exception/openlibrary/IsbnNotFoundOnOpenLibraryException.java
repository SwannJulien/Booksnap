package net.booksnap.exception.openlibrary;

public class IsbnNotFoundOnOpenLibraryException extends RuntimeException {
    public IsbnNotFoundOnOpenLibraryException(String isbn) {
        super("No book found on Open Library for ISBN: " + isbn);
    }
}
