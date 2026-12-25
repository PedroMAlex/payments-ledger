-- The core of the ledger (ADR-0001): transactions made of postings that sum to zero, never changed.
--
-- This migration runs as ledger_migration, so by the default privileges from V1 the application
-- gets only SELECT and INSERT on these tables: never UPDATE, DELETE or TRUNCATE (threat T7).

CREATE TABLE ledger_transaction (
    id                      UUID PRIMARY KEY,
    -- Commit order is not creation order, and rollbacks leave gaps; the sealing job orders by this
    -- column anyway and assigns its own gapless chain position (ADR-0006, section 4).
    sequence                BIGINT GENERATED ALWAYS AS IDENTITY NOT NULL UNIQUE,
    type                    VARCHAR(40) NOT NULL CHECK (type ~ '^[A-Z_]+$'),
    reference               VARCHAR(200),
    -- Declared up front and checked at commit: a balanced pair of postings appended later to an old
    -- transaction would keep the sum at zero, so only the count catches it.
    posting_count           SMALLINT NOT NULL CHECK (posting_count >= 2),
    -- Only a reversal points at another transaction (see the CHECK below).
    reverses_transaction_id UUID REFERENCES ledger_transaction (id),
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- A transaction is reversed at most once. The adapter matches this name to report it.
    CONSTRAINT ledger_transaction_reversed_once UNIQUE (reverses_transaction_id),
    CONSTRAINT ledger_transaction_reversal_points_back
        CHECK ((type = 'REVERSAL') = (reverses_transaction_id IS NOT NULL)),
    CONSTRAINT ledger_transaction_not_self_reversed
        CHECK (reverses_transaction_id <> id)
);

CREATE TABLE ledger_posting (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transaction_id UUID NOT NULL REFERENCES ledger_transaction (id),
    -- The foreign key to the account table arrives with the accounts themselves (issue #13).
    account_id     UUID NOT NULL,
    direction      VARCHAR(6) NOT NULL CHECK (direction IN ('DEBIT', 'CREDIT')),
    amount         BIGINT NOT NULL CHECK (amount > 0),
    currency       CHAR(3) NOT NULL CHECK (currency ~ '^[A-Z]{3}$')
);

CREATE INDEX ledger_posting_transaction_idx ON ledger_posting (transaction_id);
-- Internal accounts have no materialized balance: theirs is a sum over this index (ADR-0001, item 5).
CREATE INDEX ledger_posting_account_idx ON ledger_posting (account_id);

-- The creation time enters the seal (ADR-0006), so the application may not choose it: it can insert
-- every column except created_at, which always takes the database clock.
REVOKE INSERT ON ledger_transaction FROM ledger_app;
GRANT INSERT (id, type, reference, posting_count, reverses_transaction_id) ON ledger_transaction TO ledger_app;

-- Posting ids come only from the identity column: without this, OVERRIDING SYSTEM VALUE would let
-- the application pick them, and they give postings their order.
REVOKE INSERT ON ledger_posting FROM ledger_app;
GRANT INSERT (transaction_id, account_id, direction, amount, currency) ON ledger_posting TO ledger_app;

-- The database repeats the domain's zero-sum rule for any caller that skips the domain
-- (ADR-0001, item 3). The check is deferred to commit, because the transaction row and its postings
-- arrive in separate statements. It fires for the transaction row too, so a transaction with no
-- postings at all is refused, and for every posting, so one appended to an old transaction later
-- breaks the declared count.
CREATE FUNCTION ledger_assert_transaction_balanced() RETURNS trigger
    LANGUAGE plpgsql
    SET search_path = ${flyway:defaultSchema}, pg_temp
AS $$
DECLARE
    checked_id     UUID;
    declared_count SMALLINT;
    posting_count  BIGINT;
    currency_count BIGINT;
    debit_total    NUMERIC;
    credit_total   NUMERIC;
BEGIN
    IF TG_TABLE_NAME = 'ledger_transaction' THEN
        checked_id := NEW.id;
    ELSE
        checked_id := NEW.transaction_id;
    END IF;

    SELECT t.posting_count INTO declared_count FROM ledger_transaction t WHERE t.id = checked_id;

    -- NUMERIC sums cannot overflow, unlike BIGINT.
    SELECT count(*),
           count(DISTINCT currency),
           coalesce(sum(amount) FILTER (WHERE direction = 'DEBIT'), 0),
           coalesce(sum(amount) FILTER (WHERE direction = 'CREDIT'), 0)
      INTO posting_count, currency_count, debit_total, credit_total
      FROM ledger_posting
     WHERE transaction_id = checked_id;

    IF posting_count <> declared_count OR currency_count <> 1 OR debit_total <> credit_total THEN
        RAISE EXCEPTION 'ledger transaction % does not balance', checked_id
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE CONSTRAINT TRIGGER ledger_transaction_balanced
    AFTER INSERT ON ledger_transaction
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION ledger_assert_transaction_balanced();

CREATE CONSTRAINT TRIGGER ledger_posting_balanced
    AFTER INSERT ON ledger_posting
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION ledger_assert_transaction_balanced();
