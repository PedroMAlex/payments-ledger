package io.github.pedromalex.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.pedromalex.ledger.support.IntegrationTest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The application's role can use the schema but never change it (ADR-0001, threat T7). The
 * failure cases matter more than the success ones: each one is a privilege the role must not have.
 */
class DatabaseRolesIT extends IntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void theApplicationConnectsAsItsOwnRole() {
        assertThat(jdbc.queryForObject("SELECT current_user", String.class)).isEqualTo(APP_ROLE);
        assertThat(jdbc.queryForObject("SHOW search_path", String.class)).isEqualTo("ledger");
    }

    @Test
    void theApplicationRoleHasNoAdministrativeAttributes() {
        Boolean privileged = jdbc.queryForObject(
                "SELECT rolsuper OR rolcreaterole OR rolcreatedb OR rolbypassrls FROM pg_roles WHERE rolname = ?",
                Boolean.class, APP_ROLE);

        assertThat(privileged).isFalse();
    }

    // The Flyway history table is the one exception: it exists before V1 and stays with the
    // bootstrap login (see V1__create_database_roles.sql).
    @Test
    void everyObjectInTheLedgerSchemaIsOwnedByTheMigrationRole() {
        List<String> foreignOwned = jdbc.queryForList("""
                SELECT c.relname
                FROM pg_class c
                JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE n.nspname = 'ledger'
                  AND c.relname NOT LIKE 'flyway_schema_history%'
                  AND pg_get_userbyid(c.relowner) <> 'ledger_migration'
                """, String.class);
        String schemaOwner = jdbc.queryForObject(
                "SELECT pg_get_userbyid(nspowner) FROM pg_namespace WHERE nspname = 'ledger'", String.class);

        assertThat(foreignOwned).isEmpty();
        assertThat(schemaOwner).isEqualTo("ledger_migration");
    }

    @Test
    void theApplicationCannotCreateTables() throws SQLException {
        try (Connection app = appConnection()) {
            assertPermissionDenied(app, "CREATE TABLE ledger.intruder (id bigint)");
            assertPermissionDenied(app, "CREATE TABLE public.intruder (id bigint)");
        }
    }

    @Test
    void theApplicationCannotTouchTheMigrationHistory() throws SQLException {
        try (Connection app = appConnection()) {
            assertPermissionDenied(app, "SELECT count(*) FROM ledger.flyway_schema_history");
            assertPermissionDenied(app, "DELETE FROM ledger.flyway_schema_history");
        }
    }

    @Test
    void theApplicationCannotAssumeTheMigrationRole() throws SQLException {
        try (Connection app = appConnection()) {
            assertPermissionDenied(app, "SET ROLE ledger_migration");
        }
    }

    private static Connection appConnection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), APP_ROLE, APP_PASSWORD);
    }

    // 42501 is PostgreSQL's insufficient_privilege: the statement was refused, not merely malformed.
    private static void assertPermissionDenied(Connection connection, String sql) {
        assertThatThrownBy(() -> {
            try (var statement = connection.createStatement()) {
                statement.execute(sql);
            }
        })
                .isInstanceOf(SQLException.class)
                .extracting(e -> ((SQLException) e).getSQLState())
                .isEqualTo("42501");
    }
}
