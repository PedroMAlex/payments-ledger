package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.Money;

/** What a client application asks for when it moves money from one of its accounts. */
public record InternalTransferCommand(AccountId source, AccountId destination, Money amount) {
}
