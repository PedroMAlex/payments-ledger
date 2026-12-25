package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.Direction;
import io.github.pedromalex.ledger.domain.LedgerTransactionId;
import io.github.pedromalex.ledger.domain.Money;
import io.github.pedromalex.ledger.domain.StatementEntry;
import io.github.pedromalex.ledger.domain.StatementLine;
import io.github.pedromalex.ledger.domain.StatementPeriod;
import io.github.pedromalex.ledger.domain.StatementRepository;
import io.github.pedromalex.ledger.domain.TransactionType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;

/** Stands in for the ledger postings of each account, numbered in the order they are recorded. */
class InMemoryStatementRepository implements StatementRepository {

    private final List<Row> rows = new ArrayList<>();

    /** Records one posting on the account, after every posting recorded before it, whatever its date. */
    StatementEntry record(AccountId account, TransactionType type, Direction direction, Money amount, Instant at) {
        StatementEntry entry = new StatementEntry(rows.size() + 1L, LedgerTransactionId.random(), type, direction,
                amount, at);
        rows.add(new Row(account, entry));
        return entry;
    }

    // Like the database: the running balance goes over every posting of the account, then the filters apply.
    @Override
    public List<StatementLine> lines(AccountId account, Currency currency, StatementPeriod period,
                                     long afterPosition, int limit) {
        List<StatementLine> lines = new ArrayList<>();
        Money balance = Money.of(0, currency);
        for (Row row : rows) {
            if (!row.account().equals(account)) {
                continue;
            }
            balance = row.entry().applyTo(balance);
            if (row.entry().position() > afterPosition && period.contains(row.entry().createdAt())) {
                lines.add(new StatementLine(row.entry(), balance));
            }
        }
        return lines.stream().limit(limit).toList();
    }

    private record Row(AccountId account, StatementEntry entry) {
    }
}
