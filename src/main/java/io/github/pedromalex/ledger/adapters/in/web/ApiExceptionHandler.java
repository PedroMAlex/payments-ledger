package io.github.pedromalex.ledger.adapters.in.web;

import io.github.pedromalex.ledger.domain.AccountNotFoundException;
import io.github.pedromalex.ledger.domain.AdminKeyNotRevocableException;
import io.github.pedromalex.ledger.domain.AdminRoleRequiredException;
import io.github.pedromalex.ledger.domain.AmountAboveLimitException;
import io.github.pedromalex.ledger.domain.BootstrapRefusedException;
import io.github.pedromalex.ledger.domain.ClientNotFoundException;
import io.github.pedromalex.ledger.domain.ClientRoleRequiredException;
import io.github.pedromalex.ledger.domain.CurrencyMismatchException;
import io.github.pedromalex.ledger.domain.DestinationAccountNotFoundException;
import io.github.pedromalex.ledger.domain.IdempotencyKeyBusyException;
import io.github.pedromalex.ledger.domain.IdempotencyKeyReusedException;
import io.github.pedromalex.ledger.domain.InsufficientFundsException;
import io.github.pedromalex.ledger.domain.InvalidClientNameException;
import io.github.pedromalex.ledger.domain.InvalidHolderNameException;
import io.github.pedromalex.ledger.domain.InvalidIdempotencyKeyException;
import io.github.pedromalex.ledger.domain.InvalidStatementPageSizeException;
import io.github.pedromalex.ledger.domain.InvalidStatementPeriodException;
import io.github.pedromalex.ledger.domain.InvalidTaxIdException;
import io.github.pedromalex.ledger.domain.NonPositiveAmountException;
import io.github.pedromalex.ledger.domain.SameAccountTransferException;
import io.github.pedromalex.ledger.domain.TransferNotFoundException;
import io.github.pedromalex.ledger.domain.UnauthenticatedException;
import io.github.pedromalex.ledger.domain.UnsupportedCurrencyException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps domain errors to RFC 9457 problem responses. The details are the exceptions' own messages,
 * which never carry client input or personal data (threat T9).
 */
@RestControllerAdvice
class ApiExceptionHandler {

    // No instance: it would hold the requested path, and the answer for an account must not depend on
    // the id asked for (threat T4).
    @ExceptionHandler(AccountNotFoundException.class)
    ProblemDetail notFound(AccountNotFoundException exception) {
        return problem(HttpStatus.NOT_FOUND, exception);
    }

    @ExceptionHandler(TransferNotFoundException.class)
    ProblemDetail transferNotFound(TransferNotFoundException exception) {
        return problem(HttpStatus.NOT_FOUND, exception);
    }

    @ExceptionHandler(ClientNotFoundException.class)
    ProblemDetail clientNotFound(ClientNotFoundException exception) {
        return problem(HttpStatus.NOT_FOUND, exception);
    }

    // Each exception covers every way its credential can fail, so the answer never says what was wrong.
    @ExceptionHandler({UnauthenticatedException.class, BootstrapRefusedException.class})
    ResponseEntity<ProblemDetail> unauthenticated(RuntimeException exception) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .body(problem(HttpStatus.UNAUTHORIZED, exception));
    }

    @ExceptionHandler({AdminRoleRequiredException.class, ClientRoleRequiredException.class})
    ProblemDetail forbidden(RuntimeException exception) {
        return problem(HttpStatus.FORBIDDEN, exception);
    }

    @ExceptionHandler({AdminKeyNotRevocableException.class, IdempotencyKeyBusyException.class})
    ProblemDetail conflict(RuntimeException exception) {
        return problem(HttpStatus.CONFLICT, exception);
    }

    @ExceptionHandler({InvalidHolderNameException.class, InvalidTaxIdException.class, InvalidClientNameException.class,
            MissingAmountException.class, InvalidIdempotencyKeyException.class, MalformedRequestBodyException.class,
            InvalidStatementPeriodException.class, InvalidStatementPageSizeException.class,
            InvalidStatementCursorException.class, InvalidQueryParameterException.class})
    ProblemDetail badRequest(RuntimeException exception) {
        return problem(HttpStatus.BAD_REQUEST, exception);
    }

    @ExceptionHandler({UnsupportedCurrencyException.class, NonPositiveAmountException.class,
            AmountAboveLimitException.class, CurrencyMismatchException.class, SameAccountTransferException.class,
            DestinationAccountNotFoundException.class, InsufficientFundsException.class,
            IdempotencyKeyReusedException.class})
    ProblemDetail unprocessable(RuntimeException exception) {
        return problem(HttpStatus.UNPROCESSABLE_CONTENT, exception);
    }

    private static ProblemDetail problem(HttpStatus status, RuntimeException exception) {
        return ProblemDetail.forStatusAndDetail(status, exception.getMessage());
    }
}
