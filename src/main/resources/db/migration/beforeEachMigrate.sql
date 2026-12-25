-- Runs before every migration. From V2 on, the migration runs as ledger_migration, so every
-- object it creates is owned by that role and picks up the default privileges set in V1.
-- Before V1 the role does not exist yet, and V1 runs as the bootstrap login.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ledger_migration') THEN
        EXECUTE 'SET ROLE ledger_migration';
    END IF;
END
$$;
