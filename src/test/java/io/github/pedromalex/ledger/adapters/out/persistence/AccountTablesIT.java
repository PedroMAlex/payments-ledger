package io.github.pedromalex.ledger.adapters.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.support.IntegrationTest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The account tables defend their invariants on their own, for a caller that skips the domain: plain
 * SQL with the application's credentials (ADR-0001 item 5, Q3, Q10).
 */
class AccountTablesIT extends IntegrationTest {

    private static final String CHECK_VIOLATION = "23514";
    private static final String FOREIGN_KEY_VIOLATION = "23503";
    private static final String INSUFFICIENT_PRIVILEGE = "42501";

    @Test
    void theMigrationCreatesTheSettlementAndFeesInternalAccountsWithoutAMaterializedBalance() throws SQLException {
        for (String name : new String[] {"settlement", "fees"}) {
            assertThat(queryLong("SELECT count(*) FROM account WHERE type = 'INTERNAL' AND currency = 'BRL' "
                    + "AND document IS NULL AND holder_name = '" + name + "'")).isEqualTo(1);
        }
        assertThat(queryLong("SELECT count(*) FROM account_balance b JOIN account a ON a.id = b.account_id "
                + "WHERE a.type = 'INTERNAL'")).isZero();
    }

    @Test
    void anInternalAccountCannotGetAMaterializedBalance() throws SQLException {
        UUID settlement = UUID.fromString(queryString("SELECT id::text FROM account WHERE holder_name = 'settlement'"));
        try (Connection app = appConnection()) {
            assertRefused(() -> insertBalance(app, settlement, "INTERNAL", 0, 0), CHECK_VIOLATION);
            assertRefused(() -> insertBalance(app, settlement, "CUSTOMER", 0, 0), FOREIGN_KEY_VIOLATION);
        }
    }

    // Q10: a customer account never goes below zero, not even by a bug that skips the domain.
    @Test
    void aCustomerBalanceCannotDropBelowWhatIsHeld() throws SQLException {
        try (Connection app = appConnection()) {
            UUID account = UUID.randomUUID();
            insertAccount(app, account, "CUSTOMER", "52998224725");

            assertRefused(() -> insertBalance(app, account, "CUSTOMER", 399, 400), CHECK_VIOLATION);
            assertRefused(() -> insertBalance(app, account, "CUSTOMER", -1, 0), CHECK_VIOLATION);
            assertRefused(() -> insertBalance(app, account, "CUSTOMER", 0, -1), CHECK_VIOLATION);
            insertBalance(app, account, "CUSTOMER", 400, 400);
        }
    }

    @Test
    void aCustomerAccountNeedsADocumentAndAnInternalOneMayNotHaveIt() throws SQLException {
        try (Connection app = appConnection()) {
            assertRefused(() -> insertAccount(app, UUID.randomUUID(), "CUSTOMER", null), CHECK_VIOLATION);
            assertRefused(() -> insertAccount(app, UUID.randomUUID(), "INTERNAL", "52998224725"), CHECK_VIOLATION);
            assertRefused(() -> insertAccount(app, UUID.randomUUID(), "CUSTOMER", "5299822472X"), CHECK_VIOLATION);
        }
    }

    // Threat T4: a customer account always belongs to a registered client, and the system's own
    // accounts belong to none.
    @Test
    void aCustomerAccountBelongsToAnExistingClientAndAnInternalOneToNone() throws SQLException {
        try (Connection app = appConnection()) {
            UUID owner = insertClient(app);
            assertRefused(() -> insertAccount(app, UUID.randomUUID(), "CUSTOMER", "52998224725", null), CHECK_VIOLATION);
            assertRefused(() -> insertAccount(app, UUID.randomUUID(), "INTERNAL", null, owner), CHECK_VIOLATION);
            assertRefused(() -> insertAccount(app, UUID.randomUUID(), "CUSTOMER", "52998224725", UUID.randomUUID()),
                    FOREIGN_KEY_VIOLATION);
        }
    }

    @Test
    void theOwnerOfAnAccountCannotBeChanged() throws SQLException {
        UUID account = customerAccountWithZeroBalance();
        try (Connection app = appConnection()) {
            UUID other = insertClient(app);
            assertRefused(() -> execute(app, "UPDATE account SET owner_client_id = '" + other + "' WHERE id = '"
                    + account + "'"), INSUFFICIENT_PRIVILEGE);
        }
    }

    @Test
    void aPostingMustPointAtAnExistingAccount() throws SQLException {
        UUID settlement = UUID.fromString(queryString("SELECT id::text FROM account WHERE holder_name = 'settlement'"));
        UUID tx = UUID.randomUUID();
        try (Connection app = appConnection()) {
            app.setAutoCommit(false);
            execute(app, "INSERT INTO ledger_transaction (id, type, posting_count) VALUES ('" + tx + "', 'DEPOSIT', 2)");
            execute(app, "INSERT INTO ledger_posting (transaction_id, account_id, direction, amount, currency) "
                    + "VALUES ('" + tx + "', '" + settlement + "', 'DEBIT', 100, 'BRL')");

            assertRefused(() -> execute(app, "INSERT INTO ledger_posting (transaction_id, account_id, direction, amount, currency) "
                    + "VALUES ('" + tx + "', '" + UUID.randomUUID() + "', 'CREDIT', 100, 'BRL')"), FOREIGN_KEY_VIOLATION);
        }
    }

    @Test
    void theApplicationCannotChangeOrDeleteAccountsNorDeleteBalances() throws SQLException {
        UUID account = customerAccountWithZeroBalance();
        try (Connection app = appConnection()) {
            assertRefused(() -> execute(app, "UPDATE account SET type = 'INTERNAL' WHERE id = '" + account + "'"), INSUFFICIENT_PRIVILEGE);
            assertRefused(() -> execute(app, "DELETE FROM account_balance WHERE account_id = '" + account + "'"), INSUFFICIENT_PRIVILEGE);
            assertRefused(() -> execute(app, "DELETE FROM account WHERE id = '" + account + "'"), INSUFFICIENT_PRIVILEGE);
            assertRefused(() -> execute(app, "UPDATE account_balance SET account_type = 'INTERNAL' WHERE account_id = '"
                    + account + "'"), INSUFFICIENT_PRIVILEGE);
        }
    }

    private static UUID customerAccountWithZeroBalance() throws SQLException {
        UUID account = UUID.randomUUID();
        try (Connection app = appConnection()) {
            insertAccount(app, account, "CUSTOMER", "52998224725");
            insertBalance(app, account, "CUSTOMER", 0, 0);
        }
        return account;
    }

    // A customer account gets a client of its own as owner, so each test checks one rule at a time.
    private static void insertAccount(Connection app, UUID id, String type, String document) throws SQLException {
        insertAccount(app, id, type, document, "CUSTOMER".equals(type) ? insertClient(app) : null);
    }

    private static void insertAccount(Connection app, UUID id, String type, String document, UUID owner)
            throws SQLException {
        try (PreparedStatement insert = app.prepareStatement("INSERT INTO account "
                + "(id, type, currency, holder_name, document, owner_client_id) VALUES (?, ?, 'BRL', 'Maria Silva', ?, ?)")) {
            insert.setObject(1, id);
            insert.setString(2, type);
            insert.setString(3, document);
            insert.setObject(4, owner);
            insert.executeUpdate();
        }
    }

    private static UUID insertClient(Connection app) throws SQLException {
        UUID id = UUID.randomUUID();
        String hash = (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "");
        execute(app, "INSERT INTO client (id, name, role, api_key_hash) VALUES ('" + id + "', 'Fintech', 'CLIENT', '"
                + hash + "')");
        return id;
    }

    private static void insertBalance(Connection app, UUID account, String type, long ledgerBalance, long held)
            throws SQLException {
        try (PreparedStatement insert = app.prepareStatement(
                "INSERT INTO account_balance (account_id, account_type, ledger_balance, held_amount) VALUES (?, ?, ?, ?)")) {
            insert.setObject(1, account);
            insert.setString(2, type);
            insert.setLong(3, ledgerBalance);
            insert.setLong(4, held);
            insert.executeUpdate();
        }
    }

    private static Connection appConnection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), APP_ROLE, APP_PASSWORD);
    }

    private static void execute(Connection app, String sql) throws SQLException {
        try (var statement = app.createStatement()) {
            statement.execute(sql);
        }
    }

    private static long queryLong(String sql) throws SQLException {
        return Long.parseLong(queryString(sql));
    }

    private static String queryString(String sql) throws SQLException {
        try (Connection app = appConnection(); var statement = app.createStatement(); ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getString(1);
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
