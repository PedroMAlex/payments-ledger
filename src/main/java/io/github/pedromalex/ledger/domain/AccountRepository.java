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

    /**
     * The materialized balance of a customer account, read without a lock: good for showing, never for
     * deciding whether money may leave (ADR-0003).
     *
     * @throws IllegalStateException if the account has no materialized balance, as internal accounts do
     */
    AccountBalance materializedBalance(AccountId id);
}
