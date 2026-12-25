package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountBalance;

/** An account together with its current balances. */
public record AccountOverview(Account account, AccountBalance balance) {
}
