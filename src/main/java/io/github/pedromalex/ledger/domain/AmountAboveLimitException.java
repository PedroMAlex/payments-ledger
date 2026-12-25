package io.github.pedromalex.ledger.domain;

/** Thrown when a movement amount exceeds the per-operation ceiling (ADR-0002 item 8); the API answers 422. */
public class AmountAboveLimitException extends RuntimeException {

    public AmountAboveLimitException(Money maximum) {
        super("Movement amount exceeds the per-operation limit of " + maximum.amountMinor()
                + " minor units of " + maximum.currency().getCurrencyCode());
    }
}
