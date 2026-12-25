package io.github.pedromalex.ledger.domain;

/**
 * Thrown when a bootstrap does not create an administrator: no token configured, a wrong token or a spent
 * one. The three cases share this exception so the answer tells a caller nothing about which it was.
 */
public class BootstrapRefusedException extends RuntimeException {

    public BootstrapRefusedException() {
        super("Bootstrap refused");
    }
}
