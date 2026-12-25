package io.github.pedromalex.ledger.adapters.in.web;

import io.github.pedromalex.ledger.application.AccountStatement;
import io.github.pedromalex.ledger.domain.StatementEntry;
import io.github.pedromalex.ledger.domain.StatementLine;
import java.util.List;
import java.util.UUID;

/**
 * Answer to {@code GET /v1/accounts/{id}/statement}. Amounts are integers in minor units of {@code currency}
 * (ADR-0002 item 5); {@code nextCursor} is null on the last page.
 */
record StatementResponse(UUID accountId, String currency, List<Item> items, String nextCursor) {

    static StatementResponse from(AccountStatement statement) {
        return new StatementResponse(
                statement.account().id().value(),
                statement.account().currency().getCurrencyCode(),
                statement.lines().stream().map(Item::from).toList(),
                statement.nextAfterPosition().isPresent()
                        ? StatementCursor.encode(statement.nextAfterPosition().getAsLong())
                        : null);
    }

    record Item(String createdAt, String direction, long amount, String type, UUID transactionId,
                long balanceAfter) {

        static Item from(StatementLine line) {
            StatementEntry entry = line.entry();
            return new Item(entry.createdAt().toString(), entry.direction().name(), entry.amount().amountMinor(),
                    entry.type().name(), entry.transactionId().value(), line.balanceAfter().amountMinor());
        }
    }
}
