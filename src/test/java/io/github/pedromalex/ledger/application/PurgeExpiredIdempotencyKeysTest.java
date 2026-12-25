package io.github.pedromalex.ledger.application;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.pedromalex.ledger.domain.ClientId;
import io.github.pedromalex.ledger.domain.IdempotencyKey;
import io.github.pedromalex.ledger.domain.RequestFingerprint;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** ADR-0004 item 4: keys are kept for 24 hours. */
class PurgeExpiredIdempotencyKeysTest {

    private static final Instant NOW = Instant.parse("2026-12-25T12:00:00Z");

    private final InMemoryIdempotencyKeyRepository keys = new InMemoryIdempotencyKeyRepository();
    private final PurgeExpiredIdempotencyKeys purge =
            new PurgeExpiredIdempotencyKeys(keys, Clock.fixed(NOW, ZoneOffset.UTC));
    private final ClientId client = ClientId.random();

    @Test
    void forgetsKeysClaimedMoreThan24HoursAgoAndKeepsTheRest() {
        claim("expired", NOW.minus(Duration.ofHours(24)).minusSeconds(1));
        claim("exactly-24-hours", NOW.minus(Duration.ofHours(24)));
        claim("recent", NOW.minus(Duration.ofHours(1)));

        assertThat(purge.purge()).isEqualTo(1);
        assertThat(keys.find(client, IdempotencyKey.of("expired"))).isEmpty();
        assertThat(keys.find(client, IdempotencyKey.of("exactly-24-hours"))).isPresent();
        assertThat(keys.find(client, IdempotencyKey.of("recent"))).isPresent();
    }

    private void claim(String key, Instant claimedAt) {
        keys.claim(client, IdempotencyKey.of(key), RequestFingerprint.of("POST /v1/transfers", new byte[0]),
                claimedAt);
    }
}
