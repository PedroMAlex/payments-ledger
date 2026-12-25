package io.github.pedromalex.ledger.adapters.in.web;

import io.github.pedromalex.ledger.application.AccountOverview;
import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountBalance;
import java.util.UUID;

/**
 * Answer to {@code GET /v1/accounts/{id}}. Amounts are integers in minor units of {@code currency}
 * (ADR-0002 item 5). The document is never sent back (threat T9).
 */
record AccountBalanceResponse(UUID id, String type, String currency, String holderName,
                              long ledgerBalance, long heldAmount, long availableBalance) {

    static AccountBalanceResponse from(AccountOverview overview) {
        Account account = overview.account();
        AccountBalance balance = overview.balance();
        return new AccountBalanceResponse(account.id().value(), account.type().name(),
                account.currency().getCurrencyCode(), account.holderName(),
                balance.ledgerBalance().amountMinor(), balance.heldAmount().amountMinor(),
                balance.availableBalance().amountMinor());
    }
}
