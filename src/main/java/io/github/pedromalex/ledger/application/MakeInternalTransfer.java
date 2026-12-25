package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountBalance;
import io.github.pedromalex.ledger.domain.AccountNotFoundException;
import io.github.pedromalex.ledger.domain.AccountRepository;
import io.github.pedromalex.ledger.domain.AccountType;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.CurrencyMismatchException;
import io.github.pedromalex.ledger.domain.DestinationAccountNotFoundException;
import io.github.pedromalex.ledger.domain.Direction;
import io.github.pedromalex.ledger.domain.InsufficientFundsException;
import io.github.pedromalex.ledger.domain.InternalTransfer;
import io.github.pedromalex.ledger.domain.LedgerTransaction;
import io.github.pedromalex.ledger.domain.LedgerTransactionId;
import io.github.pedromalex.ledger.domain.LedgerTransactionRepository;
import io.github.pedromalex.ledger.domain.Money;
import io.github.pedromalex.ledger.domain.OperationLimit;
import io.github.pedromalex.ledger.domain.Posting;
import io.github.pedromalex.ledger.domain.SameAccountTransferException;
import io.github.pedromalex.ledger.domain.TransactionType;
import java.util.List;

/**
 * A client application moves money from one of its accounts to any customer account of the system, settled
 * at once (issue #17; GLOSSARY.md, "Transferência interna").
 *
 * <p>Must run inside one database transaction, which {@code config} wraps around it: the locks, the balance
 * check, the postings and both materialized balances commit together or not at all (ADR-0003 item 3;
 * threat T6).
 */
public class MakeInternalTransfer {

    // The transaction id already names the transfer; there is no outside reference to keep, as a deposit's
    // endToEndId is.
    private static final String NO_REFERENCE = null;

    private final AccountRepository accounts;
    private final LedgerTransactionRepository ledger;
    private final OperationLimit limit;

    public MakeInternalTransfer(AccountRepository accounts, LedgerTransactionRepository ledger, OperationLimit limit) {
        this.accounts = accounts;
        this.ledger = ledger;
        this.limit = limit;
    }

    public InternalTransfer transfer(Client caller, InternalTransferCommand command) {
        caller.requireClientRole();
        // Threat T4: ownership is checked before anything else about the request, so no other answer tells
        // another client's account apart from an unknown one.
        Account source = ownSourceAccount(caller, command);
        if (command.source().equals(command.destination())) {
            throw new SameAccountTransferException();
        }
        Account destination = customerDestination(command);
        Money amount = limit.validate(command.amount());
        requireCurrency(source, amount);
        requireCurrency(destination, amount);

        LockedBalances balances = lockInAscendingIdOrder(source, destination);
        // ADR-0003 item 3: only a balance read under the lock may decide whether money leaves (threat T1).
        if (amount.isGreaterThan(balances.source().availableBalance())) {
            throw new InsufficientFundsException();
        }

        LedgerTransaction transaction = LedgerTransaction.record(LedgerTransactionId.random(),
                TransactionType.INTERNAL_TRANSFER, NO_REFERENCE, List.of(
                        new Posting(source.id(), Direction.DEBIT, amount),
                        new Posting(destination.id(), Direction.CREDIT, amount)));
        ledger.append(transaction);
        accounts.updateLedgerBalance(source.id(), balances.source().ledgerBalance().minus(amount));
        accounts.updateLedgerBalance(destination.id(), balances.destination().ledgerBalance().plus(amount));
        return new InternalTransfer(transaction.id(), source.id(), destination.id(), amount);
    }

    private Account ownSourceAccount(Client caller, InternalTransferCommand command) {
        return accounts.findById(command.source())
                .filter(account -> account.isOwnedBy(caller.id()))
                .orElseThrow(AccountNotFoundException::new);
    }

    // An internal account is reported like a missing one: clients never move money into it directly.
    private Account customerDestination(InternalTransferCommand command) {
        return accounts.findById(command.destination())
                .filter(account -> account.type() == AccountType.CUSTOMER)
                .orElseThrow(DestinationAccountNotFoundException::new);
    }

    private static void requireCurrency(Account account, Money amount) {
        if (!account.currency().equals(amount.currency())) {
            throw new CurrencyMismatchException(account.currency(), amount.currency());
        }
    }

    // ADR-0003 item 2: A→B and B→A take the two locks in the same order, so they never wait on each other.
    private LockedBalances lockInAscendingIdOrder(Account source, Account destination) {
        if (source.id().compareTo(destination.id()) < 0) {
            AccountBalance sourceBalance = accounts.lockBalance(source.id());
            return new LockedBalances(sourceBalance, accounts.lockBalance(destination.id()));
        }
        AccountBalance destinationBalance = accounts.lockBalance(destination.id());
        return new LockedBalances(accounts.lockBalance(source.id()), destinationBalance);
    }

    private record LockedBalances(AccountBalance source, AccountBalance destination) {
    }
}
