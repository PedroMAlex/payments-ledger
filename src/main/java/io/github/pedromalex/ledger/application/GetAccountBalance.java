package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.AccountNotFoundException;
import io.github.pedromalex.ledger.domain.AccountRepository;
import io.github.pedromalex.ledger.domain.Client;

/**
 * A client application reads the ledger balance, the held amount and the available balance of one of its
 * own accounts (PRD #3, story 3; threat T4).
 */
public class GetAccountBalance {

    private final AccountRepository accounts;

    public GetAccountBalance(AccountRepository accounts) {
        this.accounts = accounts;
    }

    // An account of another client, or an internal one, is reported exactly like an unknown id, so the
    // answer never tells a client which ids exist (threat T4). Only customer accounts have an owner, and
    // every customer account has a materialized balance.
    public AccountOverview of(Client caller, AccountId id) {
        caller.requireClientRole();
        Account account = accounts.findById(id)
                .filter(found -> found.isOwnedBy(caller.id()))
                .orElseThrow(AccountNotFoundException::new);
        return new AccountOverview(account, accounts.materializedBalance(account.id()));
    }
}
