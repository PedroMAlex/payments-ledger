package io.github.pedromalex.ledger.domain;

/** Thrown when the payment rail does not confirm a transfer someone claims it sent. */
public class IncomingTransferNotFoundException extends RuntimeException {

    public IncomingTransferNotFoundException() {
        super("The payment rail does not know this transfer");
    }
}
