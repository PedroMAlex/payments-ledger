package io.github.pedromalex.ledger.domain;

import java.util.Objects;

/**
 * The answer given to the first request with an idempotency key, replayed as is to every repetition
 * (ADR-0004 item 3).
 *
 * @param status   the HTTP status
 * @param location the {@code Location} header, or {@code null} if the answer has none
 * @param body     the JSON body
 */
public record StoredResponse(int status, String location, String body) {

    public StoredResponse {
        Objects.requireNonNull(body, "body");
    }
}
