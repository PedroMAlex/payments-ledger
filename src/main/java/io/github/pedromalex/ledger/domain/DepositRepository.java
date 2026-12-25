package io.github.pedromalex.ledger.domain;

import java.util.Optional;

/** Port to the record of which incoming transfers were already credited, one per endToEndId (threat T2). */
public interface DepositRepository {

    /** The ledger transaction that credited this incoming transfer, if it was credited. */
    Optional<LedgerTransactionId> findTransaction(EndToEndId endToEndId);

    /**
     * Records that {@code transaction} credited this incoming transfer, in the transaction that appends it.
     * The storage refuses a second record for the same endToEndId.
     */
    void record(EndToEndId endToEndId, LedgerTransactionId transaction);
}
