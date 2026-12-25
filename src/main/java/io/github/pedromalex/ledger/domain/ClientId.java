package io.github.pedromalex.ledger.domain;

import java.util.Objects;
import java.util.UUID;

/** Identifies a client application or an administrator. Random UUIDs, like account ids. */
public record ClientId(UUID value) {

    public ClientId {
        Objects.requireNonNull(value, "value");
    }

    /** A version 4 UUID, drawn from a cryptographically strong generator. */
    public static ClientId random() {
        return new ClientId(UUID.randomUUID());
    }
}
