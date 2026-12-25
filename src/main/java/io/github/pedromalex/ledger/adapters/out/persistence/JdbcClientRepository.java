package io.github.pedromalex.ledger.adapters.out.persistence;

import io.github.pedromalex.ledger.domain.ApiKeyHash;
import io.github.pedromalex.ledger.domain.BootstrapAlreadyUsedException;
import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.ClientId;
import io.github.pedromalex.ledger.domain.ClientRepository;
import io.github.pedromalex.ledger.domain.ClientRole;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Plain JDBC over {@code client} and {@code admin_bootstrap} (V4__create_clients.sql). */
@Repository
class JdbcClientRepository implements ClientRepository {

    private final JdbcClient jdbc;

    JdbcClientRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void create(Client client) {
        jdbc.sql("""
                        INSERT INTO client (id, name, role, api_key_hash)
                        VALUES (:id, :name, :role, :apiKeyHash)
                        """)
                .param("id", client.id().value())
                .param("name", client.name())
                .param("role", client.role().name())
                .param("apiKeyHash", client.apiKeyHash().hex())
                .update();
    }

    // The exception rolls the administrator back with the failed claim. A concurrent bootstrap waits on
    // the primary key of admin_bootstrap until this one commits, then finds it spent.
    @Override
    @Transactional
    public void createBootstrapAdmin(Client admin) {
        create(admin);
        int claimed = jdbc.sql("""
                        INSERT INTO admin_bootstrap (admin_id) VALUES (:adminId)
                        ON CONFLICT (spent) DO NOTHING
                        """)
                .param("adminId", admin.id().value())
                .update();
        if (claimed == 0) {
            throw new BootstrapAlreadyUsedException();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Client> findById(ClientId id) {
        return jdbc.sql("SELECT id, name, role, api_key_hash, revoked_at FROM client WHERE id = :id")
                .param("id", id.value())
                .query((row, rowNumber) -> toClient(row))
                .optional();
    }

    // The condition keeps the first revocation's moment; the database refuses to move it anyway (V5).
    @Override
    @Transactional
    public void revoke(ClientId id) {
        jdbc.sql("UPDATE client SET revoked_at = now() WHERE id = :id AND revoked_at IS NULL")
                .param("id", id.value())
                .update();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Client> findByApiKeyHash(ApiKeyHash hash) {
        return jdbc.sql("SELECT id, name, role, api_key_hash, revoked_at FROM client WHERE api_key_hash = :hash")
                .param("hash", hash.hex())
                .query((row, rowNumber) -> toClient(row))
                .optional();
    }

    private static Client toClient(ResultSet row) throws SQLException {
        return new Client(new ClientId(row.getObject("id", UUID.class)), row.getString("name"),
                ClientRole.valueOf(row.getString("role")), new ApiKeyHash(row.getString("api_key_hash")),
                revokedAt(row));
    }

    private static Instant revokedAt(ResultSet row) throws SQLException {
        OffsetDateTime revokedAt = row.getObject("revoked_at", OffsetDateTime.class);
        return revokedAt == null ? null : revokedAt.toInstant();
    }
}
