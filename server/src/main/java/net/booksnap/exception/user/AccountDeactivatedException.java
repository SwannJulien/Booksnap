package net.booksnap.exception.user;

public class AccountDeactivatedException extends RuntimeException {
    public AccountDeactivatedException() {
        super("This account is deactivated.");
    }
}
