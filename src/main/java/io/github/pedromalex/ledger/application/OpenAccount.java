package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.AccountRepository;
import io.github.pedromalex.ledger.domain.Money;
import io.github.pedromalex.ledger.domain.TaxId;
import java.util.Currency;

/** Opens a customer account with every balance at zero (PRD #3, story 1). */
public class OpenAccount {

    private final AccountRepository accounts;

    public OpenAccount(AccountRepository accounts) {
        this.accounts = accounts;
    }

    public Account open(OpenAccountCommand command) {
        TaxId taxId = TaxId.of(command.document());
        Currency currency = Money.currencyFromClientInput(command.currency());
        Account account = Account.openCustomer(AccountId.random(), command.holderName(), taxId, currency);
        accounts.create(account);
        return account;
    }
}
