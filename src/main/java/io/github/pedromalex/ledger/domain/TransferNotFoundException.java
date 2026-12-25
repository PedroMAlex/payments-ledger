package io.github.pedromalex.ledger.domain;

/**
 * Thrown when a transfer does not exist. A transfer whose source belongs to another client is reported with
 * this same exception, so the two cases cannot be told apart (threat T4).
 */
public class TransferNotFoundException extends RuntimeException {

    public TransferNotFoundException() {
        super("Transfer not found");
    }
}
