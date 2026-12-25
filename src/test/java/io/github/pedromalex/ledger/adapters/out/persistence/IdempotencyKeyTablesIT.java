package io.github.pedromalex.ledger.adapters.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.support.IntegrationTest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The idempotency_key table defends its invariants on its own, for a caller that skips the domain: plain SQL
 * with the application's credentials (ADR-0004; threat T2).
 */
class IdempotencyKeyTablesIT extends IntegrationTest {

    private static final String UNIQUE_VIOLATION = "23505";
    private static final String CHECK_VIOLATION = "23514";
    private static final String FOREIGN_KEY_VIOLATION = "23503";
    private static final String INSUFFICIENT_PRIVILEGE = "42501";
    private static final String STRING_TOO_LONG = "22001";
    private static final String FINGERPRINT = "'\\x" + "ab".repeat(32) + "'";

    @Test
    void aClientHasOneRowPerKeyButAnotherClientMayUseTheSameKey() throws SQLException {
        try (Connection app = appConnection()) {
            UUID client = client(app);
            UUID other = client(app);
            execute(app, insert(client, "key-1"));

            assertRefused(() -> execute(app, insert(client, "key-1")), UNIQUE_VIOLATION);
            execute(app, insert(other, "key-1"));
        }
    }

    @Test
    void aKeyBelongsToAnExistingClientHasUpTo64CharactersAndAFingerprintOf32Bytes() throws SQLException {
        try (Connection app = appConnection()) {
            UUID client = client(app);

            execute(app, insert(client, "k".repeat(64)));
            assertRefused(() -> execute(app, insert(client, "k".repeat(65))), STRING_TOO_LONG);
            assertRefused(() -> execute(app, insert(client, "")), CHECK_VIOLATION);
            assertRefused(() -> execute(app, insert(UUID.randomUUID(), "key-1")), FOREIGN_KEY_VIOLATION);
            assertRefused(() -> execute(app, "INSERT INTO idempotency_key (client_id, idempotency_key, "
                    + "request_fingerprint, claimed_at) VALUES ('" + client + "', 'short', '\\xab', now())"),
                    CHECK_VIOLATION);
        }
    }

    // The answer is recorded whole, or not at all.
    @Test
    void theApplicationRecordsTheWholeAnswerOnce() throws SQLException {
        try (Connection app = appConnection()) {
            UUID client = client(app);
            execute(app, insert(client, "key-1"));

            assertRefused(() -> execute(app, "UPDATE idempotency_key SET response_status = 201 WHERE client_id = '"
                    + client + "'"), CHECK_VIOLATION);
            execute(app, "UPDATE idempotency_key SET response_status = 201, response_location = '/v1/transfers/1', "
                    + "response_body = '{}' WHERE client_id = '" + client + "'");

            assertThat(queryLong(app, "SELECT response_status FROM idempotency_key WHERE client_id = '" + client + "'"))
                    .isEqualTo(201);
        }
    }

    // The application may record the answer and purge old keys, and nothing else.
    @Test
    void theApplicationMayNotRewriteWhichRequestClaimedAKey() throws SQLException {
        try (Connection app = appConnection()) {
            UUID client = client(app);
            execute(app, insert(client, "key-1"));

            assertRefused(() -> execute(app, "UPDATE idempotency_key SET request_fingerprint = " + FINGERPRINT),
                    INSUFFICIENT_PRIVILEGE);
            assertRefused(() -> execute(app, "UPDATE idempotency_key SET claimed_at = now()"), INSUFFICIENT_PRIVILEGE);
            execute(app, "DELETE FROM idempotency_key WHERE client_id = '" + client + "'");
            assertThat(queryLong(app, "SELECT count(*) FROM idempotency_key WHERE client_id = '" + client + "'"))
                    .isZero();
        }
    }

    private static String insert(UUID client, String key) {
        return "INSERT INTO idempotency_key (client_id, idempotency_key, request_fingerprint, claimed_at) VALUES ('"
                + client + "', '" + key + "', " + FINGERPRINT + ", now())";
    }

    private static UUID client(Connection app) throws SQLException {
        UUID client = UUID.randomUUID();
        String hash = (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "");
        execute(app, "INSERT INTO client (id, name, role, api_key_hash) VALUES ('" + client + "', 'Fintech', 'CLIENT', '"
                + hash + "')");
        return client;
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
