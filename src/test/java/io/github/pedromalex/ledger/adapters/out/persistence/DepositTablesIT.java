package io.github.pedromalex.ledger.adapters.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.support.EndToEndIds;
import io.github.pedromalex.ledger.support.IntegrationTest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The deposit table and the new grant on account_balance defend their invariants on their own, for a caller
 * that skips the domain: plain SQL with the application's credentials (threat T2; ADR-0001; ADR-0003).
 */
class DepositTablesIT extends IntegrationTest {

    private static final String UNIQUE_VIOLATION = "23505";
    private static final String CHECK_VIOLATION = "23514";
    private static final String FOREIGN_KEY_VIOLATION = "23503";
    private static final String INSUFFICIENT_PRIVILEGE = "42501";

    @Test
    void anEndToEndIdIsCreditedAtMostOnce() throws SQLException {
        String endToEndId = EndToEndIds.random();
        try (Connection app = appConnection()) {
            execute(app, "INSERT INTO deposit (end_to_end_id, ledger_transaction_id) VALUES ('" + endToEndId
                    + "', '" + ledgerTransaction(app) + "')");

            assertRefused(() -> execute(app, "INSERT INTO deposit (end_to_end_id, ledger_transaction_id) VALUES ('"
                    + endToEndId + "', '" + ledgerTransaction(app) + "')"), UNIQUE_VIOLATION);
        }
    }

    @Test
    void aDepositPointsAtOneExistingLedgerTransactionAndHasAPixEndToEndId() throws SQLException {
        try (Connection app = appConnection()) {
            UUID transaction = ledgerTransaction(app);
            execute(app, "INSERT INTO deposit (end_to_end_id, ledger_transaction_id) VALUES ('" + EndToEndIds.random()
                    + "', '" + transaction + "')");

            assertRefused(() -> execute(app, "INSERT INTO deposit (end_to_end_id, ledger_transaction_id) VALUES ('"
                    + EndToEndIds.random() + "', '" + transaction + "')"), UNIQUE_VIOLATION);
            assertRefused(() -> execute(app, "INSERT INTO deposit (end_to_end_id, ledger_transaction_id) VALUES ('"
                    + EndToEndIds.random() + "', '" + UUID.randomUUID() + "')"), FOREIGN_KEY_VIOLATION);
            assertRefused(() -> execute(app, "INSERT INTO deposit (end_to_end_id, ledger_transaction_id) VALUES ('"
                    + "X".repeat(32) + "', '" + ledgerTransaction(app) + "')"), CHECK_VIOLATION);
        }
    }

    // A deposit, like the ledger transaction it points at, never changes nor disappears.
    @Test
    void theApplicationCannotChangeOrDeleteADeposit() throws SQLException {
        try (Connection app = appConnection()) {
            assertRefused(() -> execute(app, "UPDATE deposit SET received_at = now()"), INSUFFICIENT_PRIVILEGE);
            assertRefused(() -> execute(app, "DELETE FROM deposit"), INSUFFICIENT_PRIVILEGE);
        }
    }

    // ADR-0003: moving money may change the ledger balance and nothing else in account_balance, and the
    // balance still never goes negative.
    @Test
    void theApplicationMayChangeOnlyTheLedgerBalanceAndNeverBelowZero() throws SQLException {
        try (Connection app = appConnection()) {
            UUID account = customerAccount(app);

            execute(app, "UPDATE account_balance SET ledger_balance = 100 WHERE account_id = '" + account + "'");

            assertThat(queryLong(app, "SELECT ledger_balance FROM account_balance WHERE account_id = '" + account + "'"))
                    .isEqualTo(100);
            assertRefused(() -> execute(app, "UPDATE account_balance SET ledger_balance = -1 WHERE account_id = '"
                    + account + "'"), CHECK_VIOLATION);
            assertRefused(() -> execute(app, "UPDATE account_balance SET held_amount = 0 WHERE account_id = '"
                    + account + "'"), INSUFFICIENT_PRIVILEGE);
        }
    }

    // A balanced deposit-shaped transaction between the settlement account and a fresh customer account.
    private static UUID ledgerTransaction(Connection app) throws SQLException {
        UUID transaction = UUID.randomUUID();
        UUID customer = customerAccount(app);
        String settlement = queryString(app, "SELECT id::text FROM account WHERE holder_name = 'settlement'");
        app.setAutoCommit(false);
        execute(app, "INSERT INTO ledger_transaction (id, type, posting_count) VALUES ('" + transaction + "', 'DEPOSIT', 2)");
        execute(app, "INSERT INTO ledger_posting (transaction_id, account_id, direction, amount, currency) VALUES ('"
                + transaction + "', '" + settlement + "', 'DEBIT', 100, 'BRL'), ('" + transaction + "', '" + customer
                + "', 'CREDIT', 100, 'BRL')");
        app.commit();
        app.setAutoCommit(true);
        return transaction;
    }

    private static UUID customerAccount(Connection app) throws SQLException {
        UUID owner = UUID.randomUUID();
        UUID account = UUID.randomUUID();
        String hash = (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "");
        execute(app, "INSERT INTO client (id, name, role, api_key_hash) VALUES ('" + owner + "', 'Fintech', 'CLIENT', '"
                + hash + "')");
        execute(app, "INSERT INTO account (id, type, currency, holder_name, document, owner_client_id) VALUES ('"
                + account + "', 'CUSTOMER', 'BRL', 'Maria Silva', '52998224725', '" + owner + "')");
        execute(app, "INSERT INTO account_balance (account_id) VALUES ('" + account + "')");
        return account;
    }

    private static Connection appConnection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), APP_ROLE, APP_PASSWORD);
    }

    private static void execute(Connection app, String sql) throws SQLException {
        try (var statement = app.createStatement()) {
            statement.execute(sql);
        }
    }

    private static long queryLong(Connection app, String sql) throws SQLException {
        try (var statement = app.createStatement(); ResultSet result = statement.executeQuery(sql)) {
            result.next();
            return result.getLong(1);
        }
    }

    private static String queryString(Connection app, String sql) throws SQLException {
        try (var statement = app.createStatement(); ResultSet result = statement.executeQuery(sql)) {
            result.next();
            return result.getString(1);
        }
    }

    private static void assertRefused(SqlAction action, String sqlState) {
        assertThatThrownBy(action::run)
                .isInstanceOf(SQLException.class)
                .extracting(e -> ((SQLException) e).getSQLState())
                .isEqualTo(sqlState);
    }

    @FunctionalInterface
    private interface SqlAction {
        void run() throws SQLException;
    }
}
