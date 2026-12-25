package io.github.pedromalex.ledger.config;

import io.github.pedromalex.ledger.application.PurgeExpiredIdempotencyKeys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Runs the purge of idempotency keys older than 24 hours (ADR-0004 item 4). Between runs a key may live a
 * little past 24 hours; that only means a late retry still gets its recorded answer.
 */
@Configuration
@EnableScheduling
class IdempotencyKeyPurgeSchedule {

    private static final Logger LOG = LoggerFactory.getLogger(IdempotencyKeyPurgeSchedule.class);

    private final PurgeExpiredIdempotencyKeys purge;

    IdempotencyKeyPurgeSchedule(PurgeExpiredIdempotencyKeys purge) {
        this.purge = purge;
    }

    @Scheduled(fixedDelayString = "${ledger.idempotency.purge-interval:PT1H}",
            initialDelayString = "${ledger.idempotency.purge-interval:PT1H}")
    void purgeExpiredKeys() {
        int removed = purge.purge();
        LOG.info("idempotency keys purged count={}", removed);
    }
}
