package io.github.pedromalex.ledger.domain;

import java.util.Objects;

/** One line of a ledger transaction: an account, a direction and a strictly positive amount. */
public record Posting(AccountId account, Direction direction, Money amount) {

    public Posting {
        Objects.requireNonNull(account, "account");
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(amount, "amount");
        if (!amount.isPositive()) {
            throw new NonPositiveAmountException();
        }
    }

    /** The same amount on the same account, on the other side: what a reversal records. */
    Posting mirrored() {
        return new Posting(account, direction == Direction.DEBIT ? Direction.CREDIT : Direction.DEBIT, amount);
    }
}
