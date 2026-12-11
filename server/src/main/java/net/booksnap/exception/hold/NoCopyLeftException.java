package net.booksnap.exception.hold;

public class NoCopyLeftException extends RuntimeException {
    public NoCopyLeftException(String libraryName) {
        super("No copy of this book is left at " + libraryName + ": it cannot be held there.");
    }
}
