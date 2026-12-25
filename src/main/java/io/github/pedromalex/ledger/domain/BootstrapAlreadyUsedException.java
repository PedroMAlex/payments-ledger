package io.github.pedromalex.ledger.domain;

/** Thrown by {@link ClientRepository#createBootstrapAdmin} when the bootstrap token was already spent. */
public class BootstrapAlreadyUsedException extends RuntimeException {

    public BootstrapAlreadyUsedException() {
        super("The bootstrap token was already used");
    }
}
