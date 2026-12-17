package net.booksnap.exception;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import net.booksnap.exception.auth.InvalidCurrentPasswordException;
import net.booksnap.exception.auth.NoLocalIdentityException;
import net.booksnap.exception.auth.PasswordRejectedException;
import net.booksnap.exception.book.BookAlreadyExistsException;
import net.booksnap.exception.book.BookHasActiveLoanOrHoldException;
import net.booksnap.exception.book.BookNotFoundException;
import net.booksnap.exception.borrowing.BorrowingClosedException;
import net.booksnap.exception.borrowing.BorrowingNotFoundException;
import net.booksnap.exception.common.BadRequestException;
import net.booksnap.exception.common.QueryParameterTooLongException;
import net.booksnap.exception.copy.CopyHasActiveLoanOrHoldException;
import net.booksnap.exception.copy.CopyNotAvailableException;
import net.booksnap.exception.copy.CopyNotFoundException;
import net.booksnap.exception.copy.CopyStatusChangeRefusedException;
import net.booksnap.exception.cover.CoverChangeRefusedException;
import net.booksnap.exception.cover.CoverNotFoundException;
import net.booksnap.exception.cover.InvalidCoverIsbnException;
import net.booksnap.exception.dewey.DeweyCodeNotFoundException;
import net.booksnap.exception.dewey.FictionBookHasDeweyCodeException;
import net.booksnap.exception.hold.BookHasAvailableCopyException;
import net.booksnap.exception.hold.HoldRefusalReason;
import net.booksnap.exception.hold.HoldAlreadyExistsException;
import net.booksnap.exception.hold.NoCopyLeftException;
import net.booksnap.exception.library.LibraryNameTakenException;
import net.booksnap.exception.library.LibraryNotFoundException;
import net.booksnap.exception.openlibrary.IsbnNotFoundOnOpenLibraryException;
import net.booksnap.exception.openlibrary.OpenLibraryUnavailableException;
import net.booksnap.exception.user.AccountDeactivatedException;
import net.booksnap.exception.user.AccountHasLoansInProgressException;
import net.booksnap.exception.user.AccountUsedException;
import net.booksnap.exception.user.DemoAccountChangeRefusedException;
import net.booksnap.exception.user.EmailTakenException;
import net.booksnap.exception.user.OwnAccountActionRefusedException;
import net.booksnap.exception.user.UserNotFoundException;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import java.time.LocalDateTime;
import java.util.stream.Collectors;

@Slf4j
@ControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> handleIllegalArgumentException(IllegalArgumentException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.BAD_REQUEST.value(),
                ex.getMessage(),
                request.getRequestURI());
        return new ResponseEntity<>(error, HttpStatus.BAD_REQUEST);
    }

    /**
     * Declared before the catch-all: without it, a failed login would leave the
     * controller as a plain exception and come back as a 500 reading "Bad credentials".
     * The message is fixed and never {@code ex.getMessage()} — unknown email, wrong
     * password, disabled account and missing local identity must be indistinguishable
     * from the outside. The cause is logged instead, since support has nothing else.
     */
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiError> handleAuthenticationException(AuthenticationException ex, HttpServletRequest request) {
        log.info("Authentication failed on {}: {}", request.getRequestURI(), ex.getMessage());
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.UNAUTHORIZED.value(),
                "Invalid email or password",
                request.getRequestURI());
        return new ResponseEntity<>(error, HttpStatus.UNAUTHORIZED);
    }

    /**
     * A body the parser could not read. Answered 400 — a malformed request is the
     * caller's mistake, not a server fault — and, above all, without quoting it.
     *
     * <p>This handler exists for what it refuses to say. Jackson names the token it choked
     * on, so a login sent as <code>{"password": hunter2}</code> — one missing pair of
     * quotes — raises "Unrecognized token 'hunter2'". Before this, that went to the
     * catch-all below, which copied the message into the response: the password came back
     * to the caller in a 500 body, and would have gone to any proxy or log that keeps
     * them. The same request against {@code /api/v1/auth/password} returned the account's
     * current password.
     *
     * <p>Nothing is logged beyond the path, for that same reason — the message and the
     * stack trace both carry the token.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadableBody(HttpMessageNotReadableException ex, HttpServletRequest request) {
        log.info("Malformed request body on {}", request.getRequestURI());
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.BAD_REQUEST.value(),
                "Malformed request body",
                request.getRequestURI());
        return new ResponseEntity<>(error, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiError> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
        log.info("Method {} not supported on {}", ex.getMethod(), request.getRequestURI());
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.METHOD_NOT_ALLOWED.value(),
                "Method not allowed",
                request.getRequestURI());
        HttpHeaders headers = new HttpHeaders();
        if (ex.getSupportedHttpMethods() != null) {
            headers.setAllow(ex.getSupportedHttpMethods());
        }
        return new ResponseEntity<>(error, headers, HttpStatus.METHOD_NOT_ALLOWED);
    }

    /**
     * Logged in full, answered in general terms.
     *
     * <p>An exception message is written for whoever reads the logs, and routinely quotes
     * the input that caused the failure. Handing it back to the caller publishes whatever
     * the failing code happened to be holding — which is how a JSON syntax error became a
     * way of reading back a password. The stack trace goes to the log, where it is useful
     * and not world-readable.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleGeneralException(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception on {}", request.getRequestURI(), ex);
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                "Internal server error",
                request.getRequestURI());
        return new ResponseEntity<>(error, HttpStatus.INTERNAL_SERVER_ERROR);
    }

    /**
     * A query parameter that does not convert, typically an unknown enum value. Names the
     * parameter and never the value received, like the other handlers in this file.
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleArgumentTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.BAD_REQUEST.value(),
                "Invalid value for parameter '" + ex.getName() + "'",
                request.getRequestURI());
        return new ResponseEntity<>(error, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidationExceptions(MethodArgumentNotValidException ex, HttpServletRequest request) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(DefaultMessageSourceResolvable::getDefaultMessage)
                .collect(Collectors.joining("; "));

        ApiError apiError = new ApiError(
                LocalDateTime.now(),
                HttpStatus.BAD_REQUEST.value(),
                message,
                request.getRequestURI()
        );
        return new ResponseEntity<>(apiError, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler(FictionBookHasDeweyCodeException.class)
    public ResponseEntity<ApiError> handleFictionBookHasDeweyCode(FictionBookHasDeweyCodeException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.BAD_REQUEST.value(),
                ex.getMessage(),
                request.getRequestURI());
        return new ResponseEntity<>(error, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler(DeweyCodeNotFoundException.class)
    public ResponseEntity<ApiError> handleDeweyCodeNotFound(DeweyCodeNotFoundException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.NOT_FOUND.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.NOT_FOUND);
    }

    @ExceptionHandler(LibraryNotFoundException.class)
    public ResponseEntity<ApiError> handleLibraryNotFound(LibraryNotFoundException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.NOT_FOUND.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.NOT_FOUND);
    }

    @ExceptionHandler(BookNotFoundException.class)
    public ResponseEntity<ApiError> handleBookNotFound(BookNotFoundException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.NOT_FOUND.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.NOT_FOUND);
    }

    @ExceptionHandler(BookAlreadyExistsException.class)
    public ResponseEntity<BookConflictError> handleBookAlreadyExists(BookAlreadyExistsException ex, HttpServletRequest request) {
        BookConflictError error = new BookConflictError(
                LocalDateTime.now(),
                HttpStatus.CONFLICT.value(),
                ex.getMessage(),
                request.getRequestURI(),
                ex.getBookId()
        );
        return new ResponseEntity<>(error, HttpStatus.CONFLICT);
    }

    @ExceptionHandler(CopyNotFoundException.class)
    public ResponseEntity<ApiError> handleCopyNotFound(CopyNotFoundException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.NOT_FOUND.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.NOT_FOUND);
    }

    @ExceptionHandler(CoverNotFoundException.class)
    public ResponseEntity<ApiError> handleCoverNotFound(CoverNotFoundException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.NOT_FOUND.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.NOT_FOUND);
    }

    @ExceptionHandler(InvalidCoverIsbnException.class)
    public ResponseEntity<ApiError> handleInvalidCoverIsbn(InvalidCoverIsbnException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.BAD_REQUEST.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler(QueryParameterTooLongException.class)
    public ResponseEntity<ApiError> handleQueryParameterTooLong(QueryParameterTooLongException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.BAD_REQUEST.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler(IsbnNotFoundOnOpenLibraryException.class)
    public ResponseEntity<ApiError> handleIsbnNotFoundOnOpenLibrary(IsbnNotFoundOnOpenLibraryException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.NOT_FOUND.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.NOT_FOUND);
    }

    @ExceptionHandler(OpenLibraryUnavailableException.class)
    public ResponseEntity<ApiError> handleOpenLibraryUnavailable(OpenLibraryUnavailableException ex, HttpServletRequest request) {
        log.warn("Open Library could not be reached on {}", request.getRequestURI(), ex.getCause());
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.BAD_GATEWAY.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.BAD_GATEWAY);
    }

    @ExceptionHandler(CopyNotAvailableException.class)
    public ResponseEntity<ApiError> handleCopyNotAvailable(CopyNotAvailableException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.CONFLICT.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.CONFLICT);
    }

    @ExceptionHandler(CopyHasActiveLoanOrHoldException.class)
    public ResponseEntity<DeletionBlockedError> handleCopyHasActiveLoanOrHold(CopyHasActiveLoanOrHoldException ex, HttpServletRequest request) {
        DeletionBlockedError error = new DeletionBlockedError(
                LocalDateTime.now(),
                HttpStatus.CONFLICT.value(),
                ex.getMessage(),
                request.getRequestURI(),
                ex.getActiveBorrowings(),
                ex.getActiveHolds()
        );
        return new ResponseEntity<>(error, HttpStatus.CONFLICT);
    }

    @ExceptionHandler(CopyStatusChangeRefusedException.class)
    public ResponseEntity<StatusChangeRefusedError> handleCopyStatusChangeRefused(CopyStatusChangeRefusedException ex, HttpServletRequest request) {
        StatusChangeRefusedError error = new StatusChangeRefusedError(
                LocalDateTime.now(),
                HttpStatus.CONFLICT.value(),
                ex.getMessage(),
                request.getRequestURI(),
                ex.getActiveBorrowings(),
                ex.getActiveHolds()
        );
        return new ResponseEntity<>(error, HttpStatus.CONFLICT);
    }

    @ExceptionHandler(BookHasActiveLoanOrHoldException.class)
    public ResponseEntity<DeletionBlockedError> handleBookHasActiveLoanOrHold(BookHasActiveLoanOrHoldException ex, HttpServletRequest request) {
        DeletionBlockedError error = new DeletionBlockedError(
                LocalDateTime.now(),
                HttpStatus.CONFLICT.value(),
                ex.getMessage(),
                request.getRequestURI(),
                ex.getActiveBorrowings(),
                ex.getActiveHolds()
        );
        return new ResponseEntity<>(error, HttpStatus.CONFLICT);
    }

    @ExceptionHandler(LibraryNameTakenException.class)
    public ResponseEntity<ApiError> handleLibraryNameTaken(LibraryNameTakenException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.CONFLICT.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.CONFLICT);
    }

    @ExceptionHandler(EmailTakenException.class)
    public ResponseEntity<ApiError> handleEmailTaken(EmailTakenException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.CONFLICT.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.CONFLICT);
    }

    @ExceptionHandler(OwnAccountActionRefusedException.class)
    public ResponseEntity<ApiError> handleOwnAccountActionRefused(OwnAccountActionRefusedException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.FORBIDDEN.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.FORBIDDEN);
    }

    // Neither 403, which the front end replaces with a generic refusal everywhere, nor 409,
    // which the account modals already read as "email taken" or "a loan was recorded since".
    @ExceptionHandler(DemoAccountChangeRefusedException.class)
    public ResponseEntity<ApiError> handleDemoAccountChangeRefused(DemoAccountChangeRefusedException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.LOCKED.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.LOCKED);
    }

    // Same status as the demo account refusal, for the same reasons.
    @ExceptionHandler(CoverChangeRefusedException.class)
    public ResponseEntity<ApiError> handleCoverChangeRefused(CoverChangeRefusedException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.LOCKED.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.LOCKED);
    }

    @ExceptionHandler(AccountUsedException.class)
    public ResponseEntity<ApiError> handleAccountUsed(AccountUsedException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.CONFLICT.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.CONFLICT);
    }

    @ExceptionHandler(AccountHasLoansInProgressException.class)
    public ResponseEntity<ApiError> handleAccountHasLoansInProgress(AccountHasLoansInProgressException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.CONFLICT.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.CONFLICT);
    }

    @ExceptionHandler(AccountDeactivatedException.class)
    public ResponseEntity<ApiError> handleAccountDeactivated(AccountDeactivatedException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.CONFLICT.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.CONFLICT);
    }

    @ExceptionHandler(HoldAlreadyExistsException.class)
    public ResponseEntity<HoldRefusedError> handleHoldAlreadyExists(HoldAlreadyExistsException ex, HttpServletRequest request) {
        HoldRefusedError error = new HoldRefusedError(
                LocalDateTime.now(),
                HttpStatus.CONFLICT.value(),
                ex.getMessage(),
                request.getRequestURI(),
                HoldRefusalReason.duplicate_hold
        );
        return new ResponseEntity<>(error, HttpStatus.CONFLICT);
    }

    @ExceptionHandler(BookHasAvailableCopyException.class)
    public ResponseEntity<HoldRefusedError> handleBookHasAvailableCopy(BookHasAvailableCopyException ex, HttpServletRequest request) {
        HoldRefusedError error = new HoldRefusedError(
                LocalDateTime.now(),
                HttpStatus.CONFLICT.value(),
                ex.getMessage(),
                request.getRequestURI(),
                HoldRefusalReason.copy_available
        );
        return new ResponseEntity<>(error, HttpStatus.CONFLICT);
    }

    @ExceptionHandler(NoCopyLeftException.class)
    public ResponseEntity<HoldRefusedError> handleNoCopyLeft(NoCopyLeftException ex, HttpServletRequest request) {
        HoldRefusedError error = new HoldRefusedError(
                LocalDateTime.now(),
                HttpStatus.CONFLICT.value(),
                ex.getMessage(),
                request.getRequestURI(),
                HoldRefusalReason.no_copy_left
        );
        return new ResponseEntity<>(error, HttpStatus.CONFLICT);
    }

    @ExceptionHandler(BorrowingNotFoundException.class)
    public ResponseEntity<ApiError> handleBorrowingNotFound(BorrowingNotFoundException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.NOT_FOUND.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.NOT_FOUND);
    }

    @ExceptionHandler(BorrowingClosedException.class)
    public ResponseEntity<ApiError> handleBorrowingClosed(BorrowingClosedException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.CONFLICT.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.CONFLICT);
    }

    @ExceptionHandler(UserNotFoundException.class)
    public ResponseEntity<ApiError> handleUserNotFound(UserNotFoundException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.NOT_FOUND.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.NOT_FOUND);
    }

    /**
     * A 400 and not a 401: the session is valid, only the confirmation failed. Answering
     * 401 would tell the front end to send the user back to the login page after a typo.
     */
    @ExceptionHandler(InvalidCurrentPasswordException.class)
    public ResponseEntity<ApiError> handleInvalidCurrentPassword(InvalidCurrentPasswordException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.BAD_REQUEST.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.BAD_REQUEST);
    }

    /**
     * Carries the unmet rule as its message, which the form shows as is. That is the whole
     * point of the exception: a fixed message would leave the user changing one thing at a
     * time until something is accepted.
     */
    @ExceptionHandler(PasswordRejectedException.class)
    public ResponseEntity<ApiError> handlePasswordRejected(PasswordRejectedException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.BAD_REQUEST.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler(NoLocalIdentityException.class)
    public ResponseEntity<ApiError> handleNoLocalIdentity(NoLocalIdentityException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.CONFLICT.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.CONFLICT);
    }

    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ApiError> handleBadRequest(BadRequestException ex, HttpServletRequest request) {
        ApiError error = new ApiError(
                LocalDateTime.now(),
                HttpStatus.BAD_REQUEST.value(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return new ResponseEntity<>(error, HttpStatus.BAD_REQUEST);
    }


}
