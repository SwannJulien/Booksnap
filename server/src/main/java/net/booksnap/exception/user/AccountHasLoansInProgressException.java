package net.booksnap.exception.user;

public class AccountHasLoansInProgressException extends RuntimeException {
    public AccountHasLoansInProgressException() {
        super("This account has loans in progress.");
    }
}
