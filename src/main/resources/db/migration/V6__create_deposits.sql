-- Incoming transfers credited to customer accounts (issue #16; ADR-0001; threat T2).
--
-- Runs as ledger_migration, so by the default privileges from V1 the application gets only SELECT and
-- INSERT on deposit: a deposit, like the ledger transaction it points at, never changes.

CREATE TABLE deposit (
    -- One row per transfer: the rail may notify the same endToEndId again, and the primary key keeps the
    -- second notification from crediting twice even if a caller skips the domain. Format from ADR-0008.
    end_to_end_id         CHAR(32) PRIMARY KEY CHECK (end_to_end_id ~ '^E[0-9]{20}[A-Za-z0-9]{11}$'),
    ledger_transaction_id UUID NOT NULL UNIQUE REFERENCES ledger_transaction (id),
    received_at           TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- The first operation that moves money: the application may now change the ledger balance of a customer
-- account, under the lock of ADR-0003, and nothing else in account_balance. held_amount waits for holds
-- (ADR-0007), and account_balance_never_negative still guards every change.
GRANT UPDATE (ledger_balance) ON account_balance TO ledger_app;
