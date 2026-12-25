package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.IdempotencyKeyRepository;
import java.time.Clock;
import java.time.Duration;

/**
 * Forgets idempotency keys older than 24 hours (ADR-0004 item 4). After that, the same key is a new request.
 */
public class PurgeExpiredIdempotencyKeys {

    public static final Duration RETENTION = Duration.ofHours(24);

    private final IdempotencyKeyRepository keys;
    private final Clock clock;

    public PurgeExpiredIdempotencyKeys(IdempotencyKeyRepository keys, Clock clock) {
        this.keys = keys;
        this.clock = clock;
    }

    /** @return how many keys were removed */
    public int purge() {
        return keys.deleteClaimedBefore(clock.instant().minus(RETENTION));
    }
}
