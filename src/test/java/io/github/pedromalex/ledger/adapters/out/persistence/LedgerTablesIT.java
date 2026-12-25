package io.github.pedromalex.ledger.adapters.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.domain.ApiKey;
import io.github.pedromalex.ledger.support.IntegrationTest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The ledger tables defend their invariants on their own, for a caller that skips the domain: plain
 * SQL with the application's credentials (ADR-0001 items 3 and 4, threats T6 and T7).
 */
class LedgerTablesIT extends IntegrationTest {

    private static final UUID ALICE = UUID.randomUUID();
    private static final UUID BOB = UUID.randomUUID();
    private static final UUID OWNER = UUID.randomUUID();

    // Postings must point at existing accounts (V3__create_accounts.sql), and customer accounts at their
    // owning client (V5). Not @BeforeAll: the application context, and with it the migrations, starts only
    // after that.
    @BeforeEach
    void createAccounts() throws SQLException {
        try (Connection app = appConnection();
             PreparedStatement owner = app.prepareStatement(
                     "INSERT INTO client (id, name, role, api_key_hash) VALUES (?, 'Test', 'CLIENT', ?) "
                             + "ON CONFLICT (id) DO NOTHING");
             PreparedStatement insert = app.prepareStatement(
                     "INSERT INTO account (id, type, currency, holder_name, document, owner_client_id) "
                             + "VALUES (?, 'CUSTOMER', 'BRL', 'Test', '52998224725', ?) ON CONFLICT (id) DO NOTHING")) {
            owner.setObject(1, OWNER);
            owner.setString(2, ApiKey.generate().hash().hex());
            owner.executeUpdate();
            for (UUID account : new UUID[] {ALICE, BOB}) {
                insert.setObject(1, account);
                insert.setObject(2, OWNER);
                insert.executeUpdate();
            }
        }
    }

    @Test
    void aBalancedTransactionCommits() throws SQLException {
        UUID tx = UUID.randomUUID();
        try (Connection app = appTransaction()) {
            insertTransaction(app, tx, "INTERNAL_TRANSFER", null);
            insertPosting(app, tx, ALICE, "DEBIT", 1050, "BRL");
            insertPosting(app, tx, BOB, "CREDIT", 1050, "BRL");
            app.commit();
        }

        assertThat(postingCount(tx)).isEqualTo(2);
    }

    @Test
    void anUnbalancedTransactionIsRefusedAtCommit() throws SQLException {
        UUID tx = UUID.randomUUID();
        try (Connection app = appTransaction()) {
            insertTransaction(app, tx, "INTERNAL_TRANSFER", null);
            insertPosting(app, tx, ALICE, "DEBIT", 1050, "BRL");
            insertPosting(app, tx, BOB, "CREDIT", 1049, "BRL");

            assertRefused(app::commit, CHECK_VIOLATION);
        }

        assertThat(transactionExists(tx)).isFalse();
    }

    @Test
    void aTransactionWithoutPostingsIsRefusedAtCommit() throws SQLException {
        UUID tx = UUID.randomUUID();
        try (Connection app = appTransaction()) {
            insertTransaction(app, tx, "INTERNAL_TRANSFER", null);

            assertRefused(app::commit, CHECK_VIOLATION);
        }

        assertThat(transactionExists(tx)).isFalse();
    }

    @Test
    void aTransactionMixingCurrenciesIsRefusedAtCommit() throws SQLException {
        UUID tx = UUID.randomUUID();
        try (Connection app = appTransaction()) {
            insertTransaction(app, tx, "INTERNAL_TRANSFER", null, 4);
            insertPosting(app, tx, ALICE, "DEBIT", 500, "BRL");
            insertPosting(app, tx, BOB, "CREDIT", 500, "BRL");
            insertPosting(app, tx, ALICE, "DEBIT", 500, "USD");
            insertPosting(app, tx, BOB, "CREDIT", 500, "USD");

            assertRefused(app::commit, CHECK_VIOLATION);
        }
    }

    @Test
    void aPostingWithoutAPositiveAmountIsRefused() throws SQLException {
        UUID tx = UUID.randomUUID();
        try (Connection app = appTransaction()) {
            insertTransaction(app, tx, "INTERNAL_TRANSFER", null);

            assertRefused(() -> insertPosting(app, tx, ALICE, "DEBIT", 0, "BRL"), CHECK_VIOLATION);
        }
    }

    @Test
    void theApplicationCannotUpdateOrDeleteTheLedger() throws SQLException {
        UUID tx = committedTransfer();
        try (Connection app = appConnection()) {
            assertRefused(app, "UPDATE ledger_posting SET amount = 1 WHERE transaction_id = '" + tx + "'", INSUFFICIENT_PRIVILEGE);
            assertRefused(app, "DELETE FROM ledger_posting WHERE transaction_id = '" + tx + "'", INSUFFICIENT_PRIVILEGE);
            assertRefused(app, "UPDATE ledger_transaction SET reference = 'x' WHERE id = '" + tx + "'", INSUFFICIENT_PRIVILEGE);
            assertRefused(app, "DELETE FROM ledger_transaction WHERE id = '" + tx + "'", INSUFFICIENT_PRIVILEGE);
            assertRefused(app, "TRUNCATE ledger_posting, ledger_transaction", INSUFFICIENT_PRIVILEGE);
        }

        assertThat(postingCount(tx)).isEqualTo(2);
    }

    // A balanced pair added later keeps the sum at zero, but it would still move money under a past fact.
    @Test
    void postingsCannotBeAddedToATransactionAlreadyCommitted() throws SQLException {
        UUID tx = committedTransfer();
        try (Connection app = appTransaction()) {
            insertPosting(app, tx, ALICE, "DEBIT", 1000, "BRL");
            insertPosting(app, tx, BOB, "CREDIT", 1000, "BRL");

            assertRefused(app::commit, CHECK_VIOLATION);
        }

        assertThat(postingCount(tx)).isEqualTo(2);
    }

    @Test
    void theApplicationCannotChoosePostingIds() throws SQLException {
        UUID tx = UUID.randomUUID();
        try (Connection app = appTransaction()) {
            insertTransaction(app, tx, "INTERNAL_TRANSFER", null);

            assertRefused(app, "INSERT INTO ledger_posting (id, transaction_id, account_id, direction, amount, currency) "
                    + "OVERRIDING SYSTEM VALUE VALUES (1, '" + tx + "', '" + ALICE + "', 'DEBIT', 1, 'BRL')", INSUFFICIENT_PRIVILEGE);
        }
    }

    // The sealing job reads transactions in this order (ADR-0006), so the caller must not choose it.
    @Test
    void theSequenceGrowsWithEveryTransactionAndCannotBeChosen() throws SQLException {
        long first = sequenceOf(committedTransfer());
        long second = sequenceOf(committedTransfer());

        assertThat(second).isGreaterThan(first);
        try (Connection app = appConnection()) {
            assertRefused(app, "INSERT INTO ledger_transaction (id, sequence, type, posting_count) VALUES ('"
                    + UUID.randomUUID() + "', 1, 'DEPOSIT', 2)", GENERATED_ALWAYS);
        }
    }

    @Test
    void aReversalReferencesTheTransactionItCancels() throws SQLException {
        UUID original = committedTransfer();
        UUID reversal = UUID.randomUUID();
        try (Connection app = appTransaction()) {
            insertTransaction(app, reversal, "REVERSAL", original);
            insertPosting(app, reversal, ALICE, "CREDIT", 1050, "BRL");
            insertPosting(app, reversal, BOB, "DEBIT", 1050, "BRL");
            app.commit();
        }

        assertThat(transactionExists(reversal)).isTrue();
    }

    @Test
    void aTransactionCannotBeReversedTwice() throws SQLException {
        UUID original = committedTransfer();
        try (Connection app = appConnection()) {
            insertTransactionAndMirroredPostings(app, UUID.randomUUID(), original);

            assertRefused(() -> insertTransactionAndMirroredPostings(app, UUID.randomUUID(), original), UNIQUE_VIOLATION);
        }
    }

    @Test
    void aReversalMustPointAtAnExistingTransactionAndOnlyAReversalMayPointAtAll() throws SQLException {
        UUID original = committedTransfer();
        try (Connection app = appTransaction()) {
            assertRefused(() -> insertTransaction(app, UUID.randomUUID(), "REVERSAL", UUID.randomUUID()), FOREIGN_KEY_VIOLATION);
            app.rollback();
            assertRefused(() -> insertTransaction(app, UUID.randomUUID(), "REVERSAL", null), CHECK_VIOLATION);
            app.rollback();
            assertRefused(() -> insertTransaction(app, UUID.randomUUID(), "DEPOSIT", original), CHECK_VIOLATION);
        }
    }

    private static final String CHECK_VIOLATION = "23514";
    private static final String UNIQUE_VIOLATION = "23505";
    private static final String FOREIGN_KEY_VIOLATION = "23503";
    private static final String INSUFFICIENT_PRIVILEGE = "42501";
    private static final String GENERATED_ALWAYS = "428C9";

    private static UUID committedTransfer() throws SQLException {
        UUID tx = UUID.randomUUID();
        try (Connection app = appTransaction()) {
            insertTransaction(app, tx, "INTERNAL_TRANSFER", null);
            insertPosting(app, tx, ALICE, "DEBIT", 1050, "BRL");
            insertPosting(app, tx, BOB, "CREDIT", 1050, "BRL");
            app.commit();
        }
        return tx;
    }

    // Autocommit: the transaction and its postings commit together through a single statement.
    private static void insertTransactionAndMirroredPostings(Connection app, UUID reversal, UUID original) throws SQLException {
        try (var statement = app.createStatement()) {
            statement.execute("""
                    WITH t AS (INSERT INTO ledger_transaction (id, type, reverses_transaction_id, posting_count)
                               VALUES ('%1$s', 'REVERSAL', '%2$s', 2))
                    INSERT INTO ledger_posting (transaction_id, account_id, direction, amount, currency)
                    VALUES ('%1$s', '%3$s', 'CREDIT', 1050, 'BRL'), ('%1$s', '%4$s', 'DEBIT', 1050, 'BRL')
                    """.formatted(reversal, original, ALICE, BOB));
        }
    }

    private static Connection appConnection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), APP_ROLE, APP_PASSWORD);
    }

    private static Connection appTransaction() throws SQLException {
        Connection connection = appConnection();
        connection.setAutoCommit(false);
        return connection;
    }

    private static void insertTransaction(Connection app, UUID id, String type, UUID reverses) throws SQLException {
        insertTransaction(app, id, type, reverses, 2);
    }

    private static void insertTransaction(Connection app, UUID id, String type, UUID reverses, int postingCount)
            throws SQLException {
        try (PreparedStatement insert = app.prepareStatement(
                "INSERT INTO ledger_transaction (id, type, reverses_transaction_id, posting_count) VALUES (?, ?, ?, ?)")) {
            insert.setObject(1, id);
            insert.setString(2, type);
            insert.setObject(3, reverses);
            insert.setInt(4, postingCount);
            insert.executeUpdate();
        }
    }

    private static void insertPosting(Connection app, UUID tx, UUID account, String direction, long amount,
                                      String currency) throws SQLException {
        try (PreparedStatement insert = app.prepareStatement(
                "INSERT INTO ledger_posting (transaction_id, account_id, direction, amount, currency) VALUES (?, ?, ?, ?, ?)")) {
            insert.setObject(1, tx);
            insert.setObject(2, account);
            insert.setString(3, direction);
            insert.setLong(4, amount);
            insert.setString(5, currency);
            insert.executeUpdate();
        }
    }

    private static long postingCount(UUID tx) throws SQLException {
        return queryLong("SELECT count(*) FROM ledger_posting WHERE transaction_id = '" + tx + "'");
    }

    private static boolean transactionExists(UUID tx) throws SQLException {
        return queryLong("SELECT count(*) FROM ledger_transaction WHERE id = '" + tx + "'") == 1;
    }

    private static long sequenceOf(UUID tx) throws SQLException {
        return queryLong("SELECT sequence FROM ledger_transaction WHERE id = '" + tx + "'");
    }

    private static long queryLong(String sql) throws SQLException {
        try (Connection app = appConnection(); var statement = app.createStatement(); ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getLong(1);
        }
    }

    private static void assertRefused(Connection connection, String sql, String sqlState) {
        assertRefused(() -> {
            try (var statement = connection.createStatement()) {
                statement.execute(sql);
            }
        }, sqlState);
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
