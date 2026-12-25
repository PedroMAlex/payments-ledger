package io.github.pedromalex.ledger.adapters.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.pedromalex.ledger.application.PurgeExpiredIdempotencyKeys;
import io.github.pedromalex.ledger.domain.ClientId;
import io.github.pedromalex.ledger.domain.IdempotencyKey;
import io.github.pedromalex.ledger.domain.IdempotencyKeyRepository;
import io.github.pedromalex.ledger.domain.RequestFingerprint;
import io.github.pedromalex.ledger.domain.StoredResponse;
import io.github.pedromalex.ledger.support.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/** ADR-0004 item 4: keys older than 24 hours are forgotten, younger ones are kept. */
class IdempotencyKeyPurgeIT extends IntegrationTest {

    @Autowired
    private IdempotencyKeyRepository keys;

    @Autowired
    private PurgeExpiredIdempotencyKeys purge;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void removesKeysOlderThan24HoursAndKeepsTheRest() {
        ClientId client = client();
        Instant now = Instant.now();
        claim(client, "expired", now.minus(Duration.ofHours(25)));
        claim(client, "recent", now.minus(Duration.ofHours(23)));

        purge.purge();

        assertThat(jdbc.sql("SELECT idempotency_key FROM idempotency_key WHERE client_id = :client")
                .param("client", client.value()).query(String.class).list()).containsExactly("recent");
    }

    private void claim(ClientId client, String key, Instant claimedAt) {
        transaction.executeWithoutResult(status -> {
            IdempotencyKey idempotencyKey = IdempotencyKey.of(key);
            keys.claim(client, idempotencyKey, RequestFingerprint.of("POST /v1/transfers", new byte[0]), claimedAt);
            keys.recordResponse(client, idempotencyKey, new StoredResponse(201, null, "{}"));
        });
    }

    private ClientId client() {
        UUID id = UUID.randomUUID();
        String hash = (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "");
        jdbc.sql("INSERT INTO client (id, name, role, api_key_hash) VALUES (:id, 'Fintech', 'CLIENT', :hash)")
                .param("id", id).param("hash", hash).update();
        return new ClientId(id);
    }
}
