package io.github.pedromalex.ledger.domain;

/**
 * Thrown when a client sends a currency the ledger does not accept. Version 1 accepts only BRL (ADR-0002).
 *
 * <p>The rejected code is deliberately left out of the message: it is raw client input and could carry
 * anything into the logs.
 */
public class UnsupportedCurrencyException extends RuntimeException {

    public UnsupportedCurrencyException() {
        super("Unsupported currency; only BRL is accepted");
    }
}
