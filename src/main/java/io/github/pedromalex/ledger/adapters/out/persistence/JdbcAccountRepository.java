package io.github.pedromalex.ledger.adapters.out.persistence;

import io.github.pedromalex.ledger.domain.Account;
import io.github.pedromalex.ledger.domain.AccountBalance;
import io.github.pedromalex.ledger.domain.AccountId;
import io.github.pedromalex.ledger.domain.AccountRepository;
import io.github.pedromalex.ledger.domain.AccountType;
import io.github.pedromalex.ledger.domain.Money;
import io.github.pedromalex.ledger.domain.TaxId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Currency;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Plain JDBC over {@code account} and {@code account_balance} (V3__create_accounts.sql). */
@Repository
class JdbcAccountRepository implements AccountRepository {

    private final JdbcClient jdbc;

    JdbcAccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public void create(Account account) {
        jdbc.sql("""
                        INSERT INTO account (id, type, currency, holder_name, document)
                        VALUES (:id, :type, :currency, :holderName, :document)
                        """)
                .param("id", account.id().value())
                .param("type", account.type().name())
                .param("currency", account.currency().getCurrencyCode())
                .param("holderName", account.holderName())
                .param("document", account.taxId().map(TaxId::digits).orElse(null))
                .update();
        if (account.type() == AccountType.CUSTOMER) {
            // Every column but the id takes its default: a new account starts at zero, nothing held.
            jdbc.sql("INSERT INTO account_balance (account_id) VALUES (:id)")
                    .param("id", account.id().value())
                    .update();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Account> findById(AccountId id) {
        return jdbc.sql("SELECT type, currency, holder_name, document FROM account WHERE id = :id")
                .param("id", id.value())
                .query((row, rowNumber) -> toAccount(id, row))
                .optional();
    }

    @Override
    @Transactional(readOnly = true)
    public AccountBalance materializedBalance(AccountId id) {
        return jdbc.sql("""
                        SELECT b.ledger_balance, b.held_amount, a.currency
                        FROM account_balance b
                        JOIN account a ON a.id = b.account_id
                        WHERE b.account_id = :id
                        """)
                .param("id", id.value())
                .query((row, rowNumber) -> {
                    Currency currency = Currency.getInstance(row.getString("currency"));
                    return new AccountBalance(
                            Money.of(row.getLong("ledger_balance"), currency),
                            Money.of(row.getLong("held_amount"), currency));
                })
                .optional()
                .orElseThrow(() -> new IllegalStateException("Account has no materialized balance"));
    }

    private static Account toAccount(AccountId id, ResultSet row) throws SQLException {
        Currency currency = Currency.getInstance(row.getString("currency"));
        String holderName = row.getString("holder_name");
        if (AccountType.valueOf(row.getString("type")) == AccountType.INTERNAL) {
            return Account.restoreInternal(id, currency, holderName);
        }
        return Account.restoreCustomer(id, currency, holderName, TaxId.of(row.getString("document")));
    }
}
