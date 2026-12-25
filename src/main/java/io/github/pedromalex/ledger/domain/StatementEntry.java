package io.github.pedromalex.ledger.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * One posting of an account as its statement shows it, with the ledger transaction it belongs to
 * (issue #19; ADR-0001).
 *
 * @param position  orders the postings of an account; a later posting always has a greater position
 * @param createdAt when the ledger transaction was recorded
 */
public record StatementEntry(long position, LedgerTransactionId transactionId, TransactionType type,
                             Direction direction, Money amount, Instant createdAt) {

    public StatementEntry {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    /** What this posting does to the balance of its account: credits add, debits subtract. */
    public Money applyTo(Money balance) {
        return direction == Direction.CREDIT ? balance.plus(amount) : balance.minus(amount);
    }
}
