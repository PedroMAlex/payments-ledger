package io.github.pedromalex.ledger.domain;

import java.util.Currency;
import java.util.Optional;

/**
 * Port to the append-only ledger (ADR-0001). There is deliberately no update or delete: the past is
 * corrected by appending a reversal.
 */
public interface LedgerTransactionRepository {

    /**
     * Records the transaction and all its postings atomically.
     *
     * @throws TransactionAlreadyReversedException if it is a reversal of a transaction already reversed
     */
    void append(LedgerTransaction transaction);

    Optional<LedgerTransaction> findById(LedgerTransactionId id);

    /**
     * Credits minus debits over every posting of the account, in the given currency. It is the true
     * balance of any account, and the only one internal accounts have (ADR-0001 item 5).
     *
     * @throws MoneyOverflowException if the sum does not fit in a {@code long}
     */
    Money postedBalance(AccountId account, Currency currency);
}
