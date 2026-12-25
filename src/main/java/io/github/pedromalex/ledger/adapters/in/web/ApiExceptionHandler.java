package io.github.pedromalex.ledger.adapters.in.web;

import io.github.pedromalex.ledger.domain.AccountNotFoundException;
import io.github.pedromalex.ledger.domain.InvalidHolderNameException;
import io.github.pedromalex.ledger.domain.InvalidTaxIdException;
import io.github.pedromalex.ledger.domain.UnsupportedCurrencyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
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

    @ExceptionHandler({InvalidHolderNameException.class, InvalidTaxIdException.class})
    ProblemDetail badRequest(RuntimeException exception) {
        return problem(HttpStatus.BAD_REQUEST, exception);
    }

    @ExceptionHandler(UnsupportedCurrencyException.class)
    ProblemDetail unprocessable(UnsupportedCurrencyException exception) {
        return problem(HttpStatus.UNPROCESSABLE_CONTENT, exception);
    }

    private static ProblemDetail problem(HttpStatus status, RuntimeException exception) {
        return ProblemDetail.forStatusAndDetail(status, exception.getMessage());
    }
}
