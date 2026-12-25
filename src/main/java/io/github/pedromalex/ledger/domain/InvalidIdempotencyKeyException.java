package io.github.pedromalex.ledger.domain;

/** Thrown when the Idempotency-Key is missing or too long. The message never repeats the input. */
public class InvalidIdempotencyKeyException extends RuntimeException {

    public InvalidIdempotencyKeyException() {
        super("Idempotency-Key header is required and must have from 1 to " + IdempotencyKey.MAX_LENGTH
                + " characters");
    }
}
