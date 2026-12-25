package io.github.pedromalex.ledger.domain;

import java.util.Objects;
import java.util.UUID;

/**
 * Identifies an account. Random UUIDs, so nobody can discover accounts by counting (threat T4).
 *
 * <p>Ordered as PostgreSQL orders {@code uuid}: byte by byte, unsigned. Accounts are locked in this order
 * (ADR-0003 item 2), so any code that locks in SQL by {@code ORDER BY account_id} agrees with this one.
 * {@link UUID#compareTo} would not: it compares the two halves as signed numbers.
 */
public record AccountId(UUID value) implements Comparable<AccountId> {

    public AccountId {
        Objects.requireNonNull(value, "value");
    }

    /** A version 4 UUID, drawn from a cryptographically strong generator. */
    public static AccountId random() {
        return new AccountId(UUID.randomUUID());
    }

    @Override
    public int compareTo(AccountId other) {
        int high = Long.compareUnsigned(value.getMostSignificantBits(), other.value.getMostSignificantBits());
        if (high != 0) {
            return high;
        }
        return Long.compareUnsigned(value.getLeastSignificantBits(), other.value.getLeastSignificantBits());
    }
}
