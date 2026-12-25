package io.github.pedromalex.ledger.domain;

import java.util.Optional;

/** Port to where accounts and the materialized balances of customer accounts are stored. */
public interface AccountRepository {

    /**
     * Stores a new account. A customer account gets its materialized balance, all zero, in the same
     * transaction; an internal account gets none (ADR-0001 item 5).
     */
    void create(Account account);

    Optional<Account> findById(AccountId id);

    /** The internal account with this name, such as {@code settlement} (GLOSSARY.md). */
    Optional<Account> findInternal(String name);

    /**
     * The materialized balance of a customer account, read without a lock: good for showing, never for
     * deciding whether money may leave (ADR-0003).
     *
     * @throws IllegalStateException if the account has no materialized balance, as internal accounts do
     */
    AccountBalance materializedBalance(AccountId id);

    /**
     * Locks the materialized balance of a customer account until the surrounding transaction ends, and
     * returns it (ADR-0003). Several accounts are always locked in ascending id order.
     *
     * @throws IllegalStateException if the account has no materialized balance, as internal accounts do
     */
    AccountBalance lockBalance(AccountId id);

    /** Sets the ledger balance of a customer account whose balance this transaction locked. */
    void updateLedgerBalance(AccountId id, Money ledgerBalance);
}
