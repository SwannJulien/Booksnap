package net.booksnap.exception.borrowing;

public class BorrowingClosedException extends RuntimeException {
    public BorrowingClosedException() {
        super("This loan is already closed.");
    }
}
