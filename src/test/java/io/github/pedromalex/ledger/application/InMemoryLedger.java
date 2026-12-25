package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.Direction;
import io.github.pedromalex.ledger.domain.LedgerTransaction;
import io.github.pedromalex.ledger.domain.LedgerTransactionId;
import io.github.pedromalex.ledger.domain.LedgerTransactionRepository;
import io.github.pedromalex.ledger.domain.Money;
import io.github.pedromalex.ledger.domain.Posting;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Optional;

class InMemoryLedger implements LedgerTransactionRepository {

    private final List<LedgerTransaction> transactions = new ArrayList<>();

    @Override
    public void append(LedgerTransaction transaction) {
        transactions.add(transaction);
    }

    @Override
    public Optional<LedgerTransaction> findById(LedgerTransactionId id) {
        return transactions.stream().filter(t -> t.id().equals(id)).findFirst();
    }

    @Override
    public Money postedBalance(AccountId account, Currency currency) {
        Money balance = Money.of(0, currency);
        for (LedgerTransaction transaction : transactions) {
            for (Posting posting : transaction.postings()) {
                if (posting.account().equals(account)) {
                    balance = posting.direction() == Direction.CREDIT
                            ? balance.plus(posting.amount())
                            : balance.minus(posting.amount());
                }
            }
        }
        return balance;
    }
}
