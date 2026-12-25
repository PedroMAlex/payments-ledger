package io.github.pedromalex.ledger.domain;

import java.time.Instant;
import java.util.Optional;

/**
 * Port to the idempotency keys, one per client and key (ADR-0004; threat T2). The claim, the money it
 * moves and the recorded response share one database transaction: a request that fails takes its key with
 * it, and no key is ever left half done.
 */
public interface IdempotencyKeyRepository {

    /**
     * Claims the key for this request. If another transaction holds the same key, waits for it to end.
     *
     * @return true if the key is now this request's; false if a committed request already holds it
     * @throws IdempotencyKeyBusyException if the wait for another transaction with the same key times out
     */
    boolean claim(ClientId client, IdempotencyKey key, RequestFingerprint fingerprint, Instant claimedAt);

    /** Records the answer of the request that claimed the key, in the transaction that claimed it. */
    void recordResponse(ClientId client, IdempotencyKey key, StoredResponse response);

    Optional<IdempotencyRecord> find(ClientId client, IdempotencyKey key);

    /** Removes every key claimed before {@code cutoff} and tells how many there were. */
    int deleteClaimedBefore(Instant cutoff);
}
