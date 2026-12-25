package io.github.pedromalex.ledger.domain;

/**
 * The client's name for one attempt at an operation that moves money, sent in the {@code Idempotency-Key}
 * header (GLOSSARY.md, "Chave de idempotência"; ADR-0004). Repeating it never repeats the effect.
 */
public record IdempotencyKey(String value) {

    /** ADR-0004 item 1; matches the {@code idempotency_key} column. */
    public static final int MAX_LENGTH = 64;

    public IdempotencyKey {
        if (value == null || value.isBlank() || value.length() > MAX_LENGTH) {
            throw new InvalidIdempotencyKeyException();
        }
    }

    /** @throws InvalidIdempotencyKeyException if {@code value} is missing, blank or longer than 64 characters */
    public static IdempotencyKey of(String value) {
        return new IdempotencyKey(value);
    }
}
