package io.github.pedromalex.ledger.domain;

/** Thrown when a statement period does not end after it starts. */
public class InvalidStatementPeriodException extends RuntimeException {

    public InvalidStatementPeriodException() {
        super("from must be before to");
    }
}
