package io.github.pedromalex.ledger.domain;

import java.util.Objects;

/**
 * Money that arrived from another institution through the payment rail and was credited to a customer
 * account, by the ledger transaction {@code transaction} (TransactionType.DEPOSIT).
 */
public record Deposit(EndToEndId endToEndId, AccountId account, Money amount, LedgerTransactionId transaction) {

    public Deposit {
        Objects.requireNonNull(endToEndId, "endToEndId");
        Objects.requireNonNull(account, "account");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(transaction, "transaction");
    }
}
