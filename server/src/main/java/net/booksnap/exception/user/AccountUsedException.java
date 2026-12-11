package net.booksnap.exception.user;

public class AccountUsedException extends RuntimeException {
    public AccountUsedException() {
        super("This account has been used and cannot be deleted. Deactivate it instead.");
    }
}
