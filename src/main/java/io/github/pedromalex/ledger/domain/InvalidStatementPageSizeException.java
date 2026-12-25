package io.github.pedromalex.ledger.domain;

/** Thrown when a statement page would hold fewer than 1 or more than the maximum postings. */
public class InvalidStatementPageSizeException extends RuntimeException {

    public InvalidStatementPageSizeException(int maximum) {
        super("limit must be from 1 to " + maximum);
    }
}
