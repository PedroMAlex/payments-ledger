package io.github.pedromalex.ledger.domain;

/** Thrown when a transaction that already has a reversal would be reversed again. */
public class TransactionAlreadyReversedException extends RuntimeException {

    public TransactionAlreadyReversedException(LedgerTransactionId reversed) {
        super("Ledger transaction " + reversed.value() + " has already been reversed");
    }
}
