package io.github.pedromalex.ledger.domain;

/** Thrown when an idempotency key already answered a request with another body or on another route. */
public class IdempotencyKeyReusedException extends RuntimeException {

    public IdempotencyKeyReusedException() {
        super("This Idempotency-Key was already used with a different request");
    }
}
