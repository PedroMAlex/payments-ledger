package io.github.pedromalex.ledger.domain;

/**
 * Thrown when a request carries no API key, a malformed one or one that was never issued. One exception
 * for every case, so the answer never says which (threat T4).
 */
public class UnauthenticatedException extends RuntimeException {

    public UnauthenticatedException() {
        super("Unauthenticated");
    }
}
