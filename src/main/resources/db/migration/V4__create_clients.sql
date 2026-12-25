-- Client applications and administrators, known by the hash of their API key (PRD #3, stories 57 and 58;
-- threat T4).
--
-- Runs as ledger_migration, so by the default privileges from V1 the application gets only SELECT and
-- INSERT on these tables. Revocation (issue #15) will grant UPDATE on revoked_at alone.

CREATE TABLE client (
    id           UUID PRIMARY KEY,
    name         VARCHAR(100) NOT NULL CHECK (btrim(name) <> ''),
    -- An administrator registers clients and never moves money (PRD #3, story 60).
    role         VARCHAR(6) NOT NULL CHECK (role IN ('ADMIN', 'CLIENT')),
    -- The SHA-256 of the API key, in lowercase hex. The key itself is never stored: it is shown once, in
    -- the answer that issues it, and a dump of this table authenticates nobody.
    api_key_hash CHAR(64) NOT NULL CHECK (api_key_hash ~ '^[0-9a-f]{64}$'),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    revoked_at   TIMESTAMPTZ,
    -- Every request looks its caller up by this column.
    CONSTRAINT client_api_key_hash_unique UNIQUE (api_key_hash)
);

-- At most one row, ever: inserting it spends the bootstrap token. The primary key makes two concurrent
-- bootstraps wait on each other, and only the first one creates an administrator.
CREATE TABLE admin_bootstrap (
    spent    BOOLEAN PRIMARY KEY DEFAULT TRUE CHECK (spent),
    admin_id UUID NOT NULL REFERENCES client (id),
    spent_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
