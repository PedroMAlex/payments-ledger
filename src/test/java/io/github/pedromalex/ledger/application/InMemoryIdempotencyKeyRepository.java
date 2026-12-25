package io.github.pedromalex.ledger.application;

import io.github.pedromalex.ledger.domain.ClientId;
import io.github.pedromalex.ledger.domain.IdempotencyKey;
import io.github.pedromalex.ledger.domain.IdempotencyKeyRepository;
import io.github.pedromalex.ledger.domain.IdempotencyRecord;
import io.github.pedromalex.ledger.domain.RequestFingerprint;
import io.github.pedromalex.ledger.domain.StoredResponse;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Stands in for the idempotency_key table: one row per (client, key), like its primary key. It has no
 * transactions, so a rollback that takes the key away is proven by the integration tests, not here.
 */
class InMemoryIdempotencyKeyRepository implements IdempotencyKeyRepository {

    private final Map<Row, Entry> rows = new HashMap<>();

    @Override
    public boolean claim(ClientId client, IdempotencyKey key, RequestFingerprint fingerprint, Instant claimedAt) {
        return rows.putIfAbsent(new Row(client, key), new Entry(fingerprint, claimedAt, null)) == null;
    }

    @Override
    public void recordResponse(ClientId client, IdempotencyKey key, StoredResponse response) {
        rows.computeIfPresent(new Row(client, key),
                (row, entry) -> new Entry(entry.fingerprint(), entry.claimedAt(), response));
    }

    @Override
    public Optional<IdempotencyRecord> find(ClientId client, IdempotencyKey key) {
        return Optional.ofNullable(rows.get(new Row(client, key)))
                .map(entry -> new IdempotencyRecord(entry.fingerprint(), entry.response()));
    }

    @Override
    public int deleteClaimedBefore(Instant cutoff) {
        int before = rows.size();
        rows.values().removeIf(entry -> entry.claimedAt().isBefore(cutoff));
        return before - rows.size();
    }

    int size() {
        return rows.size();
    }

    private record Row(ClientId client, IdempotencyKey key) {
    }

    private record Entry(RequestFingerprint fingerprint, Instant claimedAt, StoredResponse response) {
    }
}
