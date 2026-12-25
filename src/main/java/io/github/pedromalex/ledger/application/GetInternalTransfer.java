package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.AccountRepository;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.InternalTransfer;
import io.github.pedromalex.ledger.domain.LedgerTransactionId;
import io.github.pedromalex.ledger.domain.LedgerTransactionRepository;
import io.github.pedromalex.ledger.domain.TransferNotFoundException;

/** A client application reads a transfer made from one of its accounts (issue #17). */
public class GetInternalTransfer {

    private final AccountRepository accounts;
    private final LedgerTransactionRepository ledger;

    public GetInternalTransfer(AccountRepository accounts, LedgerTransactionRepository ledger) {
        this.accounts = accounts;
        this.ledger = ledger;
    }

    // Only the owner of the source sees it; for anyone else it does not exist (threat T4).
    public InternalTransfer of(Client caller, LedgerTransactionId id) {
        caller.requireClientRole();
        return ledger.findById(id)
                .flatMap(InternalTransfer::recordedBy)
                .filter(transfer -> accounts.findById(transfer.source())
                        .map(account -> account.isOwnedBy(caller.id()))
                        .orElse(false))
                .orElseThrow(TransferNotFoundException::new);
    }
}
