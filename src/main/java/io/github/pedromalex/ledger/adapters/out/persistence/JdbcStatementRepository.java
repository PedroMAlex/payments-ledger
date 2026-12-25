package io.github.pedromalex.ledger.adapters.out.persistence;

import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.Direction;
import io.github.pedromalex.ledger.domain.LedgerTransactionId;
import io.github.pedromalex.ledger.domain.Money;
import io.github.pedromalex.ledger.domain.MoneyOverflowException;
import io.github.pedromalex.ledger.domain.StatementEntry;
import io.github.pedromalex.ledger.domain.StatementLine;
import io.github.pedromalex.ledger.domain.StatementPeriod;
import io.github.pedromalex.ledger.domain.StatementRepository;
import io.github.pedromalex.ledger.domain.TransactionType;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Currency;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the postings of one account for its statement (issue #19). The position of a posting is its id,
 * which grows with insertion order; for a customer account that is also commit order, because every write
 * takes the account's lock first (ADR-0003).
 */
@Repository
class JdbcStatementRepository implements StatementRepository {

    private final JdbcClient jdbc;

    JdbcStatementRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // The running balance is a window over every posting of the account, and the filters apply only outside
    // it: a posting dated before the period can come after one inside it, and it still moves the balance.
    // NUMERIC sums cannot overflow; the conversion below refuses what a long cannot hold.
    @Override
    @Transactional(readOnly = true)
    public List<StatementLine> lines(AccountId account, Currency currency, StatementPeriod period,
                                     long afterPosition, int limit) {
        // Only fixed fragments are appended; every value goes in as a parameter.
        StringBuilder sql = new StringBuilder("""
                SELECT * FROM (
                    SELECT p.id, p.transaction_id, p.direction, p.amount, t.type, t.created_at,
                           sum(CASE p.direction WHEN 'CREDIT' THEN p.amount ELSE -p.amount END)
                               OVER (ORDER BY p.id)::numeric AS balance_after
                    FROM ledger_posting p
                    JOIN ledger_transaction t ON t.id = p.transaction_id
                    WHERE p.account_id = :account AND p.currency = :currency
                ) line
                WHERE id > :after
                """);
        period.start().ifPresent(from -> sql.append(" AND created_at >= :from"));
        period.end().ifPresent(to -> sql.append(" AND created_at < :to"));
        sql.append(" ORDER BY id LIMIT :limit");

        JdbcClient.StatementSpec query = jdbc.sql(sql.toString())
                .param("account", account.value())
                .param("currency", currency.getCurrencyCode())
                .param("after", afterPosition)
                .param("limit", limit);
        if (period.start().isPresent()) {
            query = query.param("from", OffsetDateTime.ofInstant(period.start().get(), ZoneOffset.UTC));
        }
        if (period.end().isPresent()) {
            query = query.param("to", OffsetDateTime.ofInstant(period.end().get(), ZoneOffset.UTC));
        }
        return query.query((row, rowNumber) -> line(row, currency)).list();
    }

    private static StatementLine line(ResultSet row, Currency currency) throws SQLException {
        StatementEntry entry = new StatementEntry(
                row.getLong("id"),
                new LedgerTransactionId(row.getObject("transaction_id", UUID.class)),
                TransactionType.valueOf(row.getString("type")),
                Direction.valueOf(row.getString("direction")),
                Money.of(row.getLong("amount"), currency),
                row.getObject("created_at", OffsetDateTime.class).toInstant());
        return new StatementLine(entry, money(row.getBigDecimal("balance_after"), currency));
    }

    private static Money money(BigDecimal amount, Currency currency) {
        try {
            return Money.of(amount.longValueExact(), currency);
        } catch (ArithmeticException overflow) {
            throw new MoneyOverflowException();
        }
    }
}
