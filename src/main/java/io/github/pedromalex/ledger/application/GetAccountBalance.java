package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountBalance;
import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.AccountNotFoundException;
import io.github.pedromalex.ledger.domain.AccountRepository;
import io.github.pedromalex.ledger.domain.AccountType;
import io.github.pedromalex.ledger.domain.LedgerTransactionRepository;

/** Reports the ledger balance, the held amount and the available balance of an account (PRD #3, story 3). */
public class GetAccountBalance {

    private final AccountRepository accounts;
    private final LedgerTransactionRepository ledger;

    public GetAccountBalance(AccountRepository accounts, LedgerTransactionRepository ledger) {
        this.accounts = accounts;
        this.ledger = ledger;
    }

    public AccountOverview of(AccountId id) {
        Account account = accounts.findById(id).orElseThrow(AccountNotFoundException::new);
        return new AccountOverview(account, balanceOf(account));
    }

    // Internal accounts have no materialized row, so they never become a single contended line (Q3).
    // Holds exist only on customer accounts.
    private AccountBalance balanceOf(Account account) {
        if (account.type() == AccountType.CUSTOMER) {
            return accounts.materializedBalance(account.id());
        }
        return AccountBalance.withoutHolds(ledger.postedBalance(account.id(), account.currency()));
    }
}
