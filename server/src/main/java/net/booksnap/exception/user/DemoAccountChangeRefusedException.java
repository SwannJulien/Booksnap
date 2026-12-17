package net.booksnap.exception.user;

public class DemoAccountChangeRefusedException extends RuntimeException {
    public DemoAccountChangeRefusedException() {
        super("Demo accounts cannot be changed.");
    }
}
