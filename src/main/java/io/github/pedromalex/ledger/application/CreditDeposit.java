package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountBalance;
import io.github.pedromalex.ledger.domain.AccountNotFoundException;
import io.github.pedromalex.ledger.domain.AccountRepository;
import io.github.pedromalex.ledger.domain.AccountType;
import io.github.pedromalex.ledger.domain.CurrencyMismatchException;
import io.github.pedromalex.ledger.domain.Deposit;
import io.github.pedromalex.ledger.domain.DepositRepository;
import io.github.pedromalex.ledger.domain.Direction;
import io.github.pedromalex.ledger.domain.EndToEndId;
import io.github.pedromalex.ledger.domain.IncomingTransfer;
import io.github.pedromalex.ledger.domain.LedgerTransaction;
import io.github.pedromalex.ledger.domain.LedgerTransactionId;
import io.github.pedromalex.ledger.domain.LedgerTransactionRepository;
import io.github.pedromalex.ledger.domain.Money;
import io.github.pedromalex.ledger.domain.OperationLimit;
import io.github.pedromalex.ledger.domain.Posting;
import io.github.pedromalex.ledger.domain.TransactionType;
import java.util.List;
import java.util.Optional;

/**
 * Credits an incoming transfer the rail already confirmed: settlement is debited and the customer account
 * credited (ADR-0001; ADR-0003 item 5). Crediting the same endToEndId again changes nothing (threat T2).
 *
 * <p>Must run inside one database transaction, which {@code config} wraps around it: the lock, the postings,
 * the record of the deposit and the materialized balance commit together or not at all (threat T6). It never
 * calls the rail, so the transaction never waits on it (ADR-0008).
 */
public class CreditDeposit {

    static final String SETTLEMENT = "settlement";

    private final AccountRepository accounts;
    private final LedgerTransactionRepository ledger;
    private final DepositRepository deposits;
    private final OperationLimit limit;

    public CreditDeposit(AccountRepository accounts, LedgerTransactionRepository ledger, DepositRepository deposits,
                         OperationLimit limit) {
        this.accounts = accounts;
        this.ledger = ledger;
        this.deposits = deposits;
        this.limit = limit;
    }

    public Deposit credit(IncomingTransfer incoming) {
        EndToEndId endToEndId = incoming.endToEndId();
        // A repeat answers from what was credited before anything else is checked: the rail's account or
        // amount for this endToEndId may have changed since (the simulator forgets on restart).
        Optional<Deposit> earlier = creditedBefore(endToEndId);
        if (earlier.isPresent()) {
            return earlier.get();
        }
        Money amount = limit.validate(incoming.amount());
        Account customer = customerAccount(incoming);
        if (!customer.currency().equals(amount.currency())) {
            throw new CurrencyMismatchException(customer.currency(), amount.currency());
        }

        // Two notifications of the same transfer wait for each other on this lock, and the second one then
        // finds the record the first one committed.
        AccountBalance balance = accounts.lockBalance(customer.id());
        earlier = creditedBefore(endToEndId);
        if (earlier.isPresent()) {
            return earlier.get();
        }

        LedgerTransaction transaction = LedgerTransaction.record(LedgerTransactionId.random(),
                TransactionType.DEPOSIT, endToEndId.value(), List.of(
                        new Posting(settlement().id(), Direction.DEBIT, amount),
                        new Posting(customer.id(), Direction.CREDIT, amount)));
        ledger.append(transaction);
        deposits.record(endToEndId, transaction.id());
        accounts.updateLedgerBalance(customer.id(), balance.ledgerBalance().plus(amount));
        return new Deposit(endToEndId, customer.id(), amount, transaction.id());
    }

    // The ledger transaction is the record of what was credited: its credit posting names account and amount.
    private Optional<Deposit> creditedBefore(EndToEndId endToEndId) {
        return deposits.findTransaction(endToEndId).map(id -> {
            LedgerTransaction transaction = ledger.findById(id)
                    .orElseThrow(() -> new IllegalStateException("A deposit points at a missing ledger transaction"));
            Posting credit = transaction.postings().stream()
                    .filter(posting -> posting.direction() == Direction.CREDIT)
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("A deposit transaction has no credit"));
            return new Deposit(endToEndId, credit.account(), credit.amount(), id);
        });
    }

    // An internal account is reported like a missing one: no transfer from outside lands in it.
    private Account customerAccount(IncomingTransfer incoming) {
        return accounts.findById(incoming.destination())
                .filter(account -> account.type() == AccountType.CUSTOMER)
                .orElseThrow(AccountNotFoundException::new);
    }

    private Account settlement() {
        return accounts.findInternal(SETTLEMENT)
                .orElseThrow(() -> new IllegalStateException("The settlement account is missing"));
    }
}
