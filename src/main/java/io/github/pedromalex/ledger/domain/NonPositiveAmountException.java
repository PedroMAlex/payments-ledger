package io.github.pedromalex.ledger.domain;

/**
 * Thrown when a movement amount is zero or negative. Direction is a separate field, never the sign of
 * the amount (ADR-0002 item 4).
 */
public class NonPositiveAmountException extends RuntimeException {

    public NonPositiveAmountException() {
        super("Movement amount must be greater than zero");
    }
}
