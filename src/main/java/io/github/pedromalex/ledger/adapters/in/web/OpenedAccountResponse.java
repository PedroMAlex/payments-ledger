package io.github.pedromalex.ledger.adapters.in.web;

import io.github.pedromalex.ledger.domain.Account;
import java.util.UUID;

/** Answer to {@code POST /v1/accounts}. The document is never sent back (threat T9). */
record OpenedAccountResponse(UUID id, String type, String currency, String holderName) {

    static OpenedAccountResponse from(Account account) {
        return new OpenedAccountResponse(account.id().value(), account.type().name(),
                account.currency().getCurrencyCode(), account.holderName());
    }
}
