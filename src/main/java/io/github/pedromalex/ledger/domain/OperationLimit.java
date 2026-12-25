package io.github.pedromalex.ledger.domain;

import java.util.Objects;

/**
 * The rules every movement amount must pass: strictly positive, in the limit's currency, and no larger
 * than the per-operation ceiling (ADR-0002 items 4 and 8; threat T3).
 *
 * <p>The ceiling is a business rule and also keeps amounts within 2^53 - 1, the largest integer
 * JavaScript clients represent exactly (Q8). It is configurable, so the constructor enforces that bound:
 * a bad configuration must not silently remove that guarantee. {@link #DEFAULT} is R$ 1.000.000,00.
 */
public record OperationLimit(Money maximum) {

    public static final OperationLimit DEFAULT = new OperationLimit(Money.brl(100_000_000L));

    /** {@code Number.MAX_SAFE_INTEGER} in JavaScript. */
    static final long MAX_SAFE_JAVASCRIPT_INTEGER = (1L << 53) - 1;

    public OperationLimit {
        Objects.requireNonNull(maximum, "maximum");
        if (!maximum.isPositive()) {
            throw new IllegalArgumentException("Operation limit must be greater than zero");
        }
        if (maximum.amountMinor() > MAX_SAFE_JAVASCRIPT_INTEGER) {
            throw new IllegalArgumentException("Operation limit must not exceed 2^53 - 1 minor units");
        }
    }

    /** Returns {@code amount} unchanged if it is a valid movement amount, or throws. */
    public Money validate(Money amount) {
        // The ceiling comparison comes first because it also refuses another currency, so a foreign
        // amount is reported as a currency mismatch whatever its sign.
        if (amount.isGreaterThan(maximum)) {
            throw new AmountAboveLimitException(maximum);
        }
        if (!amount.isPositive()) {
            throw new NonPositiveAmountException();
        }
        return amount;
    }
}
