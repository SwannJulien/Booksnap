package net.booksnap.exception.common;

public class QueryParameterTooLongException extends RuntimeException {
    public QueryParameterTooLongException(String message) {
        super(message);
    }
}
