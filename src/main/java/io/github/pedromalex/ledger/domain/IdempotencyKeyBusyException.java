package io.github.pedromalex.ledger.domain;

/**
 * Thrown when another request with the same idempotency key is still running and did not finish in time.
 * Nothing happened, so the client may try again (ADR-0004, {@code lock_timeout}).
 */
public class IdempotencyKeyBusyException extends RuntimeException {

    public IdempotencyKeyBusyException() {
        super("Another request with this Idempotency-Key is still in progress; try again");
    }
}
