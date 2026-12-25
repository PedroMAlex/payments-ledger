package io.github.pedromalex.ledger.domain;

/**
 * Thrown when a request carries no API key, a malformed one, one that was never issued or one that was revoked. One exception
 * for every case, so the answer never says which (threat T4).
 */
public class UnauthenticatedException extends RuntimeException {

    public UnauthenticatedException() {
        super("Unauthenticated");
    }
}
