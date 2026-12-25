package io.github.pedromalex.ledger.domain;

import java.util.Currency;
import java.util.Objects;

/**
 * An amount of money: minor units (cents) in a {@code long} plus an ISO 4217 currency (ADR-0002).
 *
 * <p>The amount may be zero or negative, because balances can be. Movement amounts, which must be
 * strictly positive and below the per-operation ceiling, are checked by {@link OperationLimit}.
 */
public record Money(long amountMinor, Currency currency) {

    public static final Currency BRL = Currency.getInstance("BRL");

    public Money {
        Objects.requireNonNull(currency, "currency");
    }

    public static Money of(long amountMinor, Currency currency) {
        return new Money(amountMinor, currency);
    }

    public static Money brl(long amountMinor) {
        return new Money(amountMinor, BRL);
    }

    /**
     * Builds a {@code Money} from a currency code sent by a client. Only BRL is accepted in version 1,
     * matched exactly: the code is compared before any lookup, so unknown or malformed codes are
     * refused the same way as valid but unsupported ones.
     */
    public static Money fromClientInput(long amountMinor, String currencyCode) {
        return new Money(amountMinor, currencyFromClientInput(currencyCode));
    }

    /** The currency a client asked for, under the same rule as {@link #fromClientInput(long, String)}. */
    public static Currency currencyFromClientInput(String currencyCode) {
        if (!BRL.getCurrencyCode().equals(currencyCode)) {
            throw new UnsupportedCurrencyException();
        }
        return BRL;
    }

    public Money plus(Money other) {
        requireSameCurrency(other);
        try {
            return new Money(Math.addExact(amountMinor, other.amountMinor), currency);
        } catch (ArithmeticException overflow) {
            throw new MoneyOverflowException();
        }
    }

    public Money minus(Money other) {
        requireSameCurrency(other);
        try {
            return new Money(Math.subtractExact(amountMinor, other.amountMinor), currency);
        } catch (ArithmeticException overflow) {
            throw new MoneyOverflowException();
        }
    }

    public boolean isPositive() {
        return amountMinor > 0;
    }

    /** Compares only amounts in the same currency; comparing across currencies has no meaning here. */
    public boolean isGreaterThan(Money other) {
        requireSameCurrency(other);
        return amountMinor > other.amountMinor;
    }

    private void requireSameCurrency(Money other) {
        if (!currency.equals(other.currency)) {
            throw new CurrencyMismatchException(currency, other.currency);
        }
    }
}
