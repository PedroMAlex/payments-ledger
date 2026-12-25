package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.AccountRepository;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.Money;
import io.github.pedromalex.ledger.domain.TaxId;
import java.util.Currency;

/**
 * A client application opens a customer account, which belongs to it, with every balance at zero (PRD #3,
 * story 1; threat T4).
 */
public class OpenAccount {

    private final AccountRepository accounts;

    public OpenAccount(AccountRepository accounts) {
        this.accounts = accounts;
    }

    public Account open(Client caller, OpenAccountCommand command) {
        caller.requireClientRole();
        TaxId taxId = TaxId.of(command.document());
        Currency currency = Money.currencyFromClientInput(command.currency());
        Account account = Account.openCustomer(AccountId.random(), caller.id(), command.holderName(), taxId, currency);
        accounts.create(account);
        return account;
    }
}
