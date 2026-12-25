package io.github.pedromalex.ledger.domain;

/**
 * Thrown when an administrator tries to revoke the administrator key. The bootstrap token works only once,
 * so a revoked administrator key could never be replaced.
 */
public class AdminKeyNotRevocableException extends RuntimeException {

    public AdminKeyNotRevocableException() {
        super("The administrator key cannot be revoked");
    }
}
