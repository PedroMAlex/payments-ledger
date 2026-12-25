package io.github.pedromalex.ledger.domain;

import java.util.Currency;

/** Thrown when an operation mixes two currencies; the ledger never converts implicitly (ADR-0002). */
public class CurrencyMismatchException extends RuntimeException {

    public CurrencyMismatchException(Currency expected, Currency actual) {
        super("Currency mismatch: expected " + expected.getCurrencyCode() + " but got " + actual.getCurrencyCode());
    }
}
