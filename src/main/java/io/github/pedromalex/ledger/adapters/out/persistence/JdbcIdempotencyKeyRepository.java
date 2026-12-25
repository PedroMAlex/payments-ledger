package io.github.pedromalex.ledger.adapters.out.persistence;

import io.github.pedromalex.ledger.domain.ClientId;
import io.github.pedromalex.ledger.domain.IdempotencyKey;
import io.github.pedromalex.ledger.domain.IdempotencyKeyBusyException;
import io.github.pedromalex.ledger.domain.IdempotencyKeyRepository;
import io.github.pedromalex.ledger.domain.IdempotencyRecord;
import io.github.pedromalex.ledger.domain.RequestFingerprint;
import io.github.pedromalex.ledger.domain.StoredResponse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Plain JDBC over {@code idempotency_key} (V7__create_idempotency_keys.sql; ADR-0004). */
@Repository
class JdbcIdempotencyKeyRepository implements IdempotencyKeyRepository {

    private static final String LOCK_NOT_AVAILABLE = "55P03";

    private final JdbcClient jdbc;

    JdbcIdempotencyKeyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // MANDATORY: the claim is only worth something in the transaction that moves the money (ADR-0004 item 3).
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean claim(ClientId client, IdempotencyKey key, RequestFingerprint fingerprint, Instant claimedAt) {
        // ON CONFLICT DO NOTHING waits for a transaction holding the same key, like a plain INSERT, but then
        // reports the conflict without aborting this transaction, so the recorded answer can still be read.
        // The timeout covers this wait only: the account locks that follow keep waiting as ADR-0003 says.
        // ADR-0004: a duplicate waits at most 5 seconds on the unique index for the first request.
        jdbc.sql("SET LOCAL lock_timeout = '5s'").update();
        int inserted;
        try {
            inserted = jdbc.sql("""
                            INSERT INTO idempotency_key (client_id, idempotency_key, request_fingerprint, claimed_at)
                            VALUES (:client, :key, :fingerprint, :claimedAt)
                            ON CONFLICT (client_id, idempotency_key) DO NOTHING
                            """)
                    .param("client", client.value())
                    .param("key", key.value())
                    .param("fingerprint", fingerprint.hash())
                    .param("claimedAt", Timestamp.from(claimedAt))
                    .update();
        } catch (DataAccessException failure) {
            if (isLockTimeout(failure)) {
                throw new IdempotencyKeyBusyException();
            }
            throw failure;
        }
        resetLockTimeout();
        return inserted == 1;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordResponse(ClientId client, IdempotencyKey key, StoredResponse response) {
        int updated = jdbc.sql("""
                        UPDATE idempotency_key
                        SET response_status = :status, response_location = :location, response_body = :body
                        WHERE client_id = :client AND idempotency_key = :key AND response_status IS NULL
                        """)
                .param("status", response.status())
                .param("location", response.location())
                .param("body", response.body())
                .param("client", client.value())
                .param("key", key.value())
                .update();
        if (updated != 1) {
            throw new IllegalStateException("The idempotency key was not claimed in this transaction");
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<IdempotencyRecord> find(ClientId client, IdempotencyKey key) {
        return jdbc.sql("""
                        SELECT request_fingerprint, response_status, response_location, response_body
                        FROM idempotency_key WHERE client_id = :client AND idempotency_key = :key
                        """)
                .param("client", client.value())
                .param("key", key.value())
                .query(JdbcIdempotencyKeyRepository::record)
                .optional();
    }

    @Override
    @Transactional
    public int deleteClaimedBefore(Instant cutoff) {
        return jdbc.sql("DELETE FROM idempotency_key WHERE claimed_at < :cutoff")
                .param("cutoff", Timestamp.from(cutoff))
                .update();
    }

    private void resetLockTimeout() {
        jdbc.sql("SET LOCAL lock_timeout TO DEFAULT").update();
    }

    // Spring does not translate this state to a type of its own, so it is recognized by its SQLSTATE.
    private static boolean isLockTimeout(DataAccessException failure) {
        return failure.getMostSpecificCause() instanceof SQLException cause
                && LOCK_NOT_AVAILABLE.equals(cause.getSQLState());
    }

    private static IdempotencyRecord record(ResultSet row, int rowNumber) throws SQLException {
        RequestFingerprint fingerprint = RequestFingerprint.fromHash(row.getBytes("request_fingerprint"));
        int status = row.getInt("response_status");
        if (row.wasNull()) {
            return new IdempotencyRecord(fingerprint, null);
        }
        return new IdempotencyRecord(fingerprint,
                new StoredResponse(status, row.getString("response_location"), row.getString("response_body")));
    }
}
