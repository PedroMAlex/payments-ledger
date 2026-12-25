package io.github.pedromalex.ledger.domain;

import java.util.Objects;
import java.util.UUID;

/** Identifies a ledger transaction. */
public record LedgerTransactionId(UUID value) {

    public LedgerTransactionId {
        Objects.requireNonNull(value, "value");
    }

    public static LedgerTransactionId random() {
        return new LedgerTransactionId(UUID.randomUUID());
    }
}
