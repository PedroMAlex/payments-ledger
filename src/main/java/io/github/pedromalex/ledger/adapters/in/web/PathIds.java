package io.github.pedromalex.ledger.adapters.in.web;

import java.util.Optional;
import java.util.UUID;

/**
 * Reads ids that clients send as text. A missing or malformed id comes back empty, so each caller answers it
 * exactly like an unknown one and the format of an id never tells anything apart (threat T4).
 */
final class PathIds {

    private PathIds() {
    }

    static Optional<UUID> parse(String id) {
        if (id == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(id));
        } catch (IllegalArgumentException malformed) {
            return Optional.empty();
        }
    }
}
