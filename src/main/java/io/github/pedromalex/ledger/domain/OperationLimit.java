package io.github.pedromalex.ledger.domain;

import java.util.Objects;

/**
 * The rules every movement amount must pass: strictly positive, in the limit's currency, and no larger
 * than the per-operation ceiling (ADR-0002 items 4 and 8; threat T3).
 *
 * <p>The ceiling is a business rule and also keeps amounts far below 2^53, the largest integer
 * JavaScript clients represent exactly. It is configurable; {@link #DEFAULT} is R$ 1.000.000,00.
 */
public record OperationLimit(Money maximum) {

    public static final OperationLimit DEFAULT = new OperationLimit(Money.brl(100_000_000L));

    public OperationLimit {
        Objects.requireNonNull(maximum, "maximum");
        if (maximum.amountMinor() <= 0) {
            throw new IllegalArgumentException("Operation limit must be greater than zero");
        }
    }

    /** Returns {@code amount} unchanged if it is a valid movement amount, or throws. */
    public Money validate(Money amount) {
        if (!amount.currency().equals(maximum.currency())) {
            throw new CurrencyMismatchException(maximum.currency(), amount.currency());
        }
        if (amount.amountMinor() <= 0) {
            throw new NonPositiveAmountException();
        }
        if (amount.amountMinor() > maximum.amountMinor()) {
            throw new AmountAboveLimitException(maximum);
        }
        return amount;
    }
}
