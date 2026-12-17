package net.booksnap.exception.cover;

public class CoverChangeRefusedException extends RuntimeException {
    public CoverChangeRefusedException() {
        super("Covers cannot be changed in demo mode.");
    }
}
