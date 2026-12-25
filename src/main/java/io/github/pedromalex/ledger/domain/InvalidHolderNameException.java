package io.github.pedromalex.ledger.domain;

/** Thrown when an account holder name is missing, too long or has control characters. */
public class InvalidHolderNameException extends RuntimeException {

    public InvalidHolderNameException(String reason) {
        super("Invalid holder name: " + reason);
    }
}
