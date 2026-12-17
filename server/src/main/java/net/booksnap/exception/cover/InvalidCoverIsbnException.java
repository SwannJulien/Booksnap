package net.booksnap.exception.cover;

public class InvalidCoverIsbnException extends RuntimeException {
    public InvalidCoverIsbnException() {
        super("ISBN must be 10 or 13 characters long.");
    }
}
