-- Accounts and the materialized balances of customer accounts (ADR-0001 items 1, 5 and 6; Q3, Q10).
--
-- Runs as ledger_migration, so by the default privileges from V1 the application gets only SELECT
-- and INSERT on these tables. Accounts are never changed nor deleted by the application.

CREATE TABLE account (
    -- Random UUIDs, never a sequence, so nobody can discover accounts by counting (Q6).
    id          UUID PRIMARY KEY,
    type        VARCHAR(8) NOT NULL CHECK (type IN ('CUSTOMER', 'INTERNAL')),
    currency    CHAR(3) NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    holder_name VARCHAR(200) NOT NULL CHECK (btrim(holder_name) <> ''),
    -- CPF (11 digits) or CNPJ (14 digits). Personal data: never logged (threat T9).
    document    VARCHAR(14) CHECK (document ~ '^[0-9]{11}([0-9]{3})?$'),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT account_only_customers_have_a_document CHECK ((type = 'CUSTOMER') = (document IS NOT NULL)),
    -- Target of the foreign key below that keeps internal accounts out of account_balance.
    CONSTRAINT account_id_type_unique UNIQUE (id, type)
);

-- Internal accounts are found by name, which names a single one.
CREATE UNIQUE INDEX account_internal_name_unique ON account (holder_name) WHERE type = 'INTERNAL';

-- Only customer accounts have a materialized balance, so internal accounts never become a single row
-- that every transaction locks (ADR-0003 item 5). account_type exists only to make the database
-- enforce that, through the composite foreign key.
CREATE TABLE account_balance (
    account_id     UUID PRIMARY KEY,
    account_type   VARCHAR(8) NOT NULL DEFAULT 'CUSTOMER' CHECK (account_type = 'CUSTOMER'),
    ledger_balance BIGINT NOT NULL DEFAULT 0,
    held_amount    BIGINT NOT NULL DEFAULT 0 CHECK (held_amount >= 0),
    -- Q10: a customer account never goes negative, even if a bug skips the domain's balance check.
    CONSTRAINT account_balance_never_negative CHECK (ledger_balance - held_amount >= 0),
    CONSTRAINT account_balance_customer_account
        FOREIGN KEY (account_id, account_type) REFERENCES account (id, type)
);

-- No UPDATE yet: the first operation that moves money grants it on ledger_balance and held_amount
-- only, under the lock of ADR-0003. A balance row is never deleted.

-- Announced in V2: a posting always belongs to an account that exists.
ALTER TABLE ledger_posting
    ADD CONSTRAINT ledger_posting_account_fk FOREIGN KEY (account_id) REFERENCES account (id);

-- The system accounts (GLOSSARY.md): settlement holds money in transit with the external settler,
-- fees holds fees. Their balance is the sum of their postings (ADR-0001 item 5).
INSERT INTO account (id, type, currency, holder_name)
VALUES (gen_random_uuid(), 'INTERNAL', 'BRL', 'settlement'),
       (gen_random_uuid(), 'INTERNAL', 'BRL', 'fees');
