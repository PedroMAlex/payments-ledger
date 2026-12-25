package io.github.pedromalex.ledger.adapters.out.persistence;

import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.Direction;
import io.github.pedromalex.ledger.domain.LedgerTransaction;
import io.github.pedromalex.ledger.domain.LedgerTransactionId;
import io.github.pedromalex.ledger.domain.LedgerTransactionRepository;
import io.github.pedromalex.ledger.domain.Money;
import io.github.pedromalex.ledger.domain.MoneyOverflowException;
import io.github.pedromalex.ledger.domain.Posting;
import io.github.pedromalex.ledger.domain.TransactionAlreadyReversedException;
import io.github.pedromalex.ledger.domain.TransactionType;
import java.math.BigDecimal;
import java.util.Currency;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Plain JDBC over the append-only ledger tables (V2__create_ledger_tables.sql). It only ever inserts
 * and selects; the application's database role could not do anything else anyway.
 */
@Repository
class JdbcLedgerTransactionRepository implements LedgerTransactionRepository {

    // Named in V2__create_ledger_tables.sql.
    private static final String ALREADY_REVERSED_CONSTRAINT = "ledger_transaction_reversed_once";

    private final JdbcClient jdbc;

    JdbcLedgerTransactionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public void append(LedgerTransaction transaction) {
        insertTransaction(transaction);
        // Posting ids grow with insertion order, which is how findById gives them back.
        for (Posting posting : transaction.postings()) {
            jdbc.sql("""
                            INSERT INTO ledger_posting (transaction_id, account_id, direction, amount, currency)
                            VALUES (:transactionId, :accountId, :direction, :amount, :currency)
                            """)
                    .param("transactionId", transaction.id().value())
                    .param("accountId", posting.account().value())
                    .param("direction", posting.direction().name())
                    .param("amount", posting.amount().amountMinor())
                    .param("currency", posting.amount().currency().getCurrencyCode())
                    .update();
        }
    }

    private void insertTransaction(LedgerTransaction transaction) {
        UUID reversed = transaction.reversedTransactionId().map(LedgerTransactionId::value).orElse(null);
        try {
            jdbc.sql("""
                            INSERT INTO ledger_transaction (id, type, reference, posting_count, reverses_transaction_id)
                            VALUES (:id, :type, :reference, :postingCount, :reversed)
                            """)
                    .param("id", transaction.id().value())
                    .param("type", transaction.type().name())
                    .param("reference", transaction.reference().orElse(null))
                    .param("postingCount", transaction.postings().size())
                    .param("reversed", reversed)
                    .update();
        } catch (DuplicateKeyException duplicate) {
            if (reversed != null && String.valueOf(duplicate.getMessage()).contains(ALREADY_REVERSED_CONSTRAINT)) {
                throw new TransactionAlreadyReversedException(new LedgerTransactionId(reversed));
            }
            throw duplicate;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LedgerTransaction> findById(LedgerTransactionId id) {
        return jdbc.sql("SELECT type, reference, reverses_transaction_id FROM ledger_transaction WHERE id = :id")
                .param("id", id.value())
                .query((row, rowNumber) -> {
                    UUID reversed = row.getObject("reverses_transaction_id", UUID.class);
                    return LedgerTransaction.restore(
                            id,
                            TransactionType.valueOf(row.getString("type")),
                            row.getString("reference"),
                            reversed == null ? null : new LedgerTransactionId(reversed),
                            postingsOf(id));
                })
                .optional();
    }

    private List<Posting> postingsOf(LedgerTransactionId id) {
        return jdbc.sql("""
                        SELECT account_id, direction, amount, currency
                        FROM ledger_posting
                        WHERE transaction_id = :id
                        ORDER BY id
                        """)
                .param("id", id.value())
                .query((row, rowNumber) -> new Posting(
                        new AccountId(row.getObject("account_id", UUID.class)),
                        Direction.valueOf(row.getString("direction")),
                        Money.of(row.getLong("amount"), Currency.getInstance(row.getString("currency")))))
                .list();
    }

    @Override
    @Transactional(readOnly = true)
    public Money postedBalance(AccountId account, Currency currency) {
        // NUMERIC in the database cannot overflow; the conversion below refuses what a long cannot hold.
        BigDecimal balance = jdbc.sql("""
                        SELECT coalesce(sum(CASE direction WHEN 'CREDIT' THEN amount ELSE -amount END), 0)::numeric
                        FROM ledger_posting
                        WHERE account_id = :accountId AND currency = :currency
                        """)
                .param("accountId", account.value())
                .param("currency", currency.getCurrencyCode())
                .query(BigDecimal.class)
                .single();
        try {
            return Money.of(balance.longValueExact(), currency);
        } catch (ArithmeticException overflow) {
            throw new MoneyOverflowException();
        }
    }
}
