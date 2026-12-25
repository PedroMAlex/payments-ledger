package io.github.pedromalex.ledger.domain;

/** Thrown when the available balance of the source account does not cover the amount (threat T1). */
public class InsufficientFundsException extends RuntimeException {

    public InsufficientFundsException() {
        super("Insufficient funds");
    }
}
