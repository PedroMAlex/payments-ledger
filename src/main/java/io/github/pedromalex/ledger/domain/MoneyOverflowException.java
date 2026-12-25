package io.github.pedromalex.ledger.domain;

/**
 * Thrown when money arithmetic leaves the range of {@code long}. Wrapping around silently would turn a
 * huge credit into a debit (threat T3), so overflow is always an error.
 */
public class MoneyOverflowException extends ArithmeticException {

    public MoneyOverflowException() {
        super("Money arithmetic overflowed");
    }
}
