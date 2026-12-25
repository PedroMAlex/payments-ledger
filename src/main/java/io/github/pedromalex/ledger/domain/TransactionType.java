package io.github.pedromalex.ledger.domain;

/** The business fact a ledger transaction records (GLOSSARY.md). */
public enum TransactionType {
    /** Money arriving from the settlement bank into a customer account. */
    DEPOSIT,
    INTERNAL_TRANSFER,
    /** Turns a hold into postings (ADR-0007). */
    CAPTURE,
    /** Returns part or all of a captured payment; not a reversal (ADR-0007). */
    REFUND,
    /** Money leaving through the payment rail (ADR-0008). */
    EXTERNAL_TRANSFER,
    /** Cancels another transaction with its postings mirrored; built only by {@link LedgerTransaction#reversalOf}. */
    REVERSAL
}
