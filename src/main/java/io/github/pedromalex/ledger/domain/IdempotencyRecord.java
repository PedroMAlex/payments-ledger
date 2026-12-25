package io.github.pedromalex.ledger.domain;

import java.util.Objects;

/**
 * What is kept for a committed idempotency key: which request claimed it and what it answered.
 *
 * @param response {@code null} only inside the transaction that claimed the key, before it records the answer
 */
public record IdempotencyRecord(RequestFingerprint fingerprint, StoredResponse response) {

    public IdempotencyRecord {
        Objects.requireNonNull(fingerprint, "fingerprint");
    }
}
