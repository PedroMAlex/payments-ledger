package io.github.pedromalex.archfixtures.compliant.application;

import io.github.pedromalex.archfixtures.compliant.domain.AccountRepository;
import io.github.pedromalex.archfixtures.compliant.domain.Money;

public class GetBalance {

    private final AccountRepository accounts;

    public GetBalance(AccountRepository accounts) {
        this.accounts = accounts;
    }

    public Money of(String accountId) {
        return accounts.balanceOf(accountId);
    }
}
