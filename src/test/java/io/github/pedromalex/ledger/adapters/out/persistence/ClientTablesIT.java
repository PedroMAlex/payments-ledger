package io.github.pedromalex.ledger.adapters.out.persistence;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.support.IntegrationTest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The client tables defend their invariants on their own, for a caller that skips the domain: plain SQL
 * with the application's credentials (threat T4).
 *
 * <p>Nothing here commits a row to {@code admin_bootstrap}: that would spend the run's bootstrap token
 * (see {@code AdminBootstrap}). Those statements run in a transaction that is rolled back.
 */
class ClientTablesIT extends IntegrationTest {

    private static final String UNIQUE_VIOLATION = "23505";
    private static final String CHECK_VIOLATION = "23514";
    private static final String INSUFFICIENT_PRIVILEGE = "42501";

    private static final String HASH = "0".repeat(64);

    // Deleting the claim would re-arm the bootstrap token, and changing a hash or a role would hand a
    // client someone else's key or the administrator's powers.
    @Test
    void theApplicationCanNeitherReArmTheBootstrapNorRewriteAClient() throws SQLException {
        try (Connection app = appConnection()) {
            assertRefused(() -> execute(app, "DELETE FROM admin_bootstrap"), INSUFFICIENT_PRIVILEGE);
            assertRefused(() -> execute(app, "UPDATE admin_bootstrap SET admin_id = admin_id"), INSUFFICIENT_PRIVILEGE);
            assertRefused(() -> execute(app, "UPDATE client SET role = 'ADMIN'"), INSUFFICIENT_PRIVILEGE);
            assertRefused(() -> execute(app, "UPDATE client SET api_key_hash = api_key_hash"), INSUFFICIENT_PRIVILEGE);
            assertRefused(() -> execute(app, "DELETE FROM client"), INSUFFICIENT_PRIVILEGE);
        }
    }

    // Issue #15: the application may revoke a key, and nothing more. Once revoked, a key stays revoked,
    // even for a caller that skips the domain: clearing revoked_at would bring a dead key back to life.
    @Test
    void aRevokedKeyCannotBeRevivedNorItsRevocationRewritten() throws SQLException {
        try (Connection app = appConnection()) {
            UUID client = insertClient(app, randomHash(), "CLIENT");

            execute(app, "UPDATE client SET revoked_at = now() WHERE id = '" + client + "'");

            assertRefused(() -> execute(app, "UPDATE client SET revoked_at = NULL WHERE id = '" + client + "'"),
                    CHECK_VIOLATION);
            assertRefused(() -> execute(app, "UPDATE client SET revoked_at = now() + interval '1 day' WHERE id = '"
                    + client + "'"), CHECK_VIOLATION);
            assertRefused(() -> execute(app, "UPDATE client SET name = 'x' WHERE id = '" + client + "'"),
                    INSUFFICIENT_PRIVILEGE);
        }
    }

    @Test
    void theBootstrapCanBeSpentOnlyOnce() throws SQLException {
        try (Connection app = appConnection()) {
            app.setAutoCommit(false);
            UUID first = insertClient(app, randomHash(), "ADMIN");
            UUID second = insertClient(app, randomHash(), "ADMIN");
            // Whether or not the run's bootstrap already happened, a second claim is refused.
            execute(app, "INSERT INTO admin_bootstrap (admin_id) VALUES ('" + first + "') ON CONFLICT DO NOTHING");

            assertRefused(() -> execute(app, "INSERT INTO admin_bootstrap (admin_id) VALUES ('" + second + "')"),
                    UNIQUE_VIOLATION);
            app.rollback();
            assertRefused(() -> execute(app,
                    "INSERT INTO admin_bootstrap (spent, admin_id) VALUES (FALSE, '" + first + "')"), CHECK_VIOLATION);
            app.rollback();
        }
    }

    @Test
    void twoClientsCannotShareAKeyHash() throws SQLException {
        String hash = randomHash();
        try (Connection app = appConnection()) {
            insertClient(app, hash, "CLIENT");

            assertRefused(() -> insertClient(app, hash, "CLIENT"), UNIQUE_VIOLATION);
        }
    }

    @Test
    void onlyASha256InHexIsAcceptedAsKeyHash() throws SQLException {
        try (Connection app = appConnection()) {
            assertRefused(() -> insertClient(app, "plk_" + "A".repeat(60), "CLIENT"), CHECK_VIOLATION);
            assertRefused(() -> insertClient(app, HASH.toUpperCase().replace('0', 'A'), "CLIENT"), CHECK_VIOLATION);
        }
    }

    @Test
    void theRoleIsAdminOrClient() throws SQLException {
        try (Connection app = appConnection()) {
            assertRefused(() -> insertClient(app, randomHash(), "ROOT"), CHECK_VIOLATION);
        }
    }

    private static UUID insertClient(Connection app, String hash, String role) throws SQLException {
        UUID id = UUID.randomUUID();
        execute(app, "INSERT INTO client (id, name, role, api_key_hash) VALUES ('" + id + "', 'Fintech', '"
                + role + "', '" + hash + "')");
        return id;
    }

    private static String randomHash() {
        return (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "");
    }

    private static Connection appConnection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), APP_ROLE, APP_PASSWORD);
    }

    private static void execute(Connection app, String sql) throws SQLException {
        try (var statement = app.createStatement()) {
            statement.execute(sql);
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
