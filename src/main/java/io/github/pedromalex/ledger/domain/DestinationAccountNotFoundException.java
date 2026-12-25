package io.github.pedromalex.ledger.domain;

/**
 * Thrown when the destination of a transfer is not a customer account. The destination usually belongs to
 * another client, so unlike the source it is reported apart. That makes it an enumeration oracle, which
 * threat T4 answers with a rate limit on these errors; the limit arrives with issue #20.
 */
public class DestinationAccountNotFoundException extends RuntimeException {

    public DestinationAccountNotFoundException() {
        super("Destination account not found");
    }
}
