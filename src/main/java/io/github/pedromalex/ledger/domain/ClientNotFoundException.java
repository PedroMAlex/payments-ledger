package io.github.pedromalex.ledger.domain;

/** Thrown when a client does not exist. */
public class ClientNotFoundException extends RuntimeException {

    public ClientNotFoundException() {
        super("Client not found");
    }
}
