-- Idempotency keys of the operations that move money (issue #18; ADR-0004; threat T2).
--
-- Runs as ledger_migration, so by the default privileges from V1 the application gets SELECT and INSERT.
-- The row is inserted first, in the same transaction as the postings, and the answer is written into it
-- before the commit: there is no committed "in progress" state, and a request that fails rolls its key back.

CREATE TABLE idempotency_key (
    client_id           UUID        NOT NULL REFERENCES client (id),
    -- The client's own name for the request, so it is unique per client only. ADR-0004 item 1: up to 64.
    idempotency_key     VARCHAR(64) NOT NULL CHECK (length(idempotency_key) > 0),
    -- SHA-256 of the route and the exact request body; another body under the same key is refused.
    request_fingerprint BYTEA       NOT NULL CHECK (octet_length(request_fingerprint) = 32),
    claimed_at          TIMESTAMPTZ NOT NULL,
    response_status     SMALLINT    CHECK (response_status BETWEEN 100 AND 599),
    response_location   TEXT,
    response_body       TEXT,
    -- A concurrent duplicate waits on this key until the first request ends (ADR-0004 item 3).
    PRIMARY KEY (client_id, idempotency_key),
    -- The answer is written whole, or not at all.
    CONSTRAINT idempotency_key_whole_response CHECK (
        (response_status IS NULL) = (response_body IS NULL)
        AND (response_location IS NULL OR response_status IS NOT NULL))
);

-- The purge job removes keys older than 24 hours (ADR-0004 item 4).
CREATE INDEX idempotency_key_claimed_at ON idempotency_key (claimed_at);

-- The application writes the answer once into the row it claimed, and the purge job deletes old rows.
-- Which request claimed a key, and when, never changes.
GRANT UPDATE (response_status, response_location, response_body) ON idempotency_key TO ledger_app;
GRANT DELETE ON idempotency_key TO ledger_app;
