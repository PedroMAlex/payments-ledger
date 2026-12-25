package io.github.pedromalex.ledger.domain;

/** Thrown when a client name is missing, too long or has control characters. */
public class InvalidClientNameException extends RuntimeException {

    public InvalidClientNameException(String reason) {
        super("Invalid client name: " + reason);
    }
}
