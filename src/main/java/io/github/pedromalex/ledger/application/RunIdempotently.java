package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.Client;
import io.github.pedromalex.ledger.domain.IdempotencyKey;
import io.github.pedromalex.ledger.domain.IdempotencyKeyRepository;
import io.github.pedromalex.ledger.domain.IdempotencyKeyReusedException;
import io.github.pedromalex.ledger.domain.IdempotencyRecord;
import io.github.pedromalex.ledger.domain.RequestFingerprint;
import io.github.pedromalex.ledger.domain.StoredResponse;
import java.time.Clock;
import java.util.function.Supplier;

/**
 * Runs an operation that moves money at most once per client and Idempotency-Key, and answers every
 * repetition with the first answer (ADR-0004, "Idempotência na entrada"; threat T2).
 *
 * <p>Must run inside one database transaction, which {@code config} wraps around it, and the operation must
 * join it: the claim, the postings and the recorded answer commit together. An operation that fails rolls
 * the claim back, so the client may repeat the same key later.
 */
public class RunIdempotently {

    private final IdempotencyKeyRepository keys;
    private final Clock clock;

    public RunIdempotently(IdempotencyKeyRepository keys, Clock clock) {
        this.keys = keys;
        this.clock = clock;
    }

    /**
     * @param operation names the route, so the same key on another route counts as another request
     * @param body      the exact bytes of the request body
     * @throws io.github.pedromalex.ledger.domain.InvalidIdempotencyKeyException if the key is missing or too long
     * @throws IdempotencyKeyReusedException if the key already answered a different request
     * @throws io.github.pedromalex.ledger.domain.IdempotencyKeyBusyException if the same key is still running
     */
    public StoredResponse run(Client caller, String key, String operation, byte[] body,
                              Supplier<StoredResponse> action) {
        IdempotencyKey idempotencyKey = IdempotencyKey.of(key);
        RequestFingerprint fingerprint = RequestFingerprint.of(operation, body);
        if (!keys.claim(caller.id(), idempotencyKey, fingerprint, clock.instant())) {
            return recordedAnswer(caller, idempotencyKey, fingerprint);
        }
        StoredResponse response = action.get();
        keys.recordResponse(caller.id(), idempotencyKey, response);
        return response;
    }

    private StoredResponse recordedAnswer(Client caller, IdempotencyKey key, RequestFingerprint fingerprint) {
        IdempotencyRecord recorded = keys.find(caller.id(), key)
                .orElseThrow(() -> new IllegalStateException("A claimed idempotency key disappeared"));
        if (!recorded.fingerprint().equals(fingerprint)) {
            throw new IdempotencyKeyReusedException();
        }
        if (recorded.response() == null) {
            // Only the claiming transaction can see a key without its answer, and it never asks again.
            throw new IllegalStateException("A committed idempotency key has no recorded response");
        }
        return recorded.response();
    }
}
