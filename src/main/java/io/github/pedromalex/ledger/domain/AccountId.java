package io.github.pedromalex.ledger.domain;

import java.util.Objects;
import java.util.UUID;

/** Identifies an account. Random UUIDs, so nobody can discover accounts by counting (threat T4). */
public record AccountId(UUID value) {

    public AccountId {
        Objects.requireNonNull(value, "value");
    }

    /** A version 4 UUID, drawn from a cryptographically strong generator. */
    public static AccountId random() {
        return new AccountId(UUID.randomUUID());
    }
}
