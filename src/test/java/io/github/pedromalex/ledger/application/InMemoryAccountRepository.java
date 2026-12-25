package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountBalance;
import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.AccountRepository;
import io.github.pedromalex.ledger.domain.AccountType;
import io.github.pedromalex.ledger.domain.Money;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Stands in for the database: accounts plus the materialized balances of customer accounts. */
class InMemoryAccountRepository implements AccountRepository {

    private final Map<AccountId, Account> accounts = new HashMap<>();
    private final Map<AccountId, AccountBalance> materialized = new HashMap<>();
    private final List<AccountId> locked = new ArrayList<>();

    @Override
    public void create(Account account) {
        accounts.put(account.id(), account);
        if (account.type() == AccountType.CUSTOMER) {
            Money zero = Money.of(0, account.currency());
            materialized.put(account.id(), new AccountBalance(zero, zero));
        }
    }

    @Override
    public Optional<Account> findById(AccountId id) {
        return Optional.ofNullable(accounts.get(id));
    }

    @Override
    public Optional<Account> findInternal(String name) {
        return accounts.values().stream()
                .filter(account -> account.type() == AccountType.INTERNAL && account.holderName().equals(name))
                .findFirst();
    }

    @Override
    public AccountBalance lockBalance(AccountId id) {
        locked.add(id);
        return materializedBalance(id);
    }

    @Override
    public void updateLedgerBalance(AccountId id, Money ledgerBalance) {
        AccountBalance current = materializedBalance(id);
        materialized.put(id, new AccountBalance(ledgerBalance, current.heldAmount()));
    }

    @Override
    public AccountBalance materializedBalance(AccountId id) {
        AccountBalance balance = materialized.get(id);
        if (balance == null) {
            throw new IllegalStateException("No materialized balance");
        }
        return balance;
    }

    /** Every account whose balance was locked, in the order the locks were taken. */
    List<AccountId> lockOrder() {
        return List.copyOf(locked);
    }

    int size() {
        return accounts.size();
    }

    /** Lets a test give a customer account a balance, as a future transfer would. */
    void setMaterializedBalance(AccountId id, AccountBalance balance) {
        materialized.put(id, balance);
    }
}
