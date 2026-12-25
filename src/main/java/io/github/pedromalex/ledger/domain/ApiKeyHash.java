package io.github.pedromalex.ledger.domain;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * The SHA-256 of an API key, as 64 lowercase hex digits. It is all the system keeps of a key (threat T4):
 * a database dump gives no key that authenticates.
 */
public record ApiKeyHash(String hex) {

    private static final Pattern SHA_256_HEX = Pattern.compile("[0-9a-f]{64}");

    public ApiKeyHash {
        Objects.requireNonNull(hex, "hex");
        if (!SHA_256_HEX.matcher(hex).matches()) {
            throw new IllegalArgumentException("Not a SHA-256 in lowercase hex");
        }
    }
}
