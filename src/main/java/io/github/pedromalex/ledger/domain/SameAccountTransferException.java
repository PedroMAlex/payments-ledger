package io.github.pedromalex.ledger.domain;

/** Thrown when a transfer names the same account as source and destination. */
public class SameAccountTransferException extends RuntimeException {

    public SameAccountTransferException() {
        super("Source and destination must be different accounts");
    }
}
