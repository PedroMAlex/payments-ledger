package io.github.pedromalex.ledger.domain;

/**
 * Thrown when a ledger transaction would not sum to zero: fewer than two postings, debits different
 * from credits, or postings in more than one currency (ADR-0001 item 3).
 */
public class UnbalancedTransactionException extends RuntimeException {

    public UnbalancedTransactionException(String reason) {
        super("Unbalanced ledger transaction: " + reason);
    }
}
