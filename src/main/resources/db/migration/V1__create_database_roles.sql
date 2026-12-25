-- Two roles split who changes the schema from who runs the application (ADR-0001, threat T7).
--
-- ledger_migration owns every object in the ledger schema. Nobody logs in as it: Flyway connects
-- with a bootstrap login and switches to it before each migration (see beforeEachMigrate.sql).
-- This first migration is the only one that runs as the bootstrap login, because the role does
-- not exist yet.
--
-- ledger_app is the login the application uses. It can read and insert, but never change the
-- schema. UPDATE and DELETE are granted table by table in later migrations, and never on the
-- ledger tables, so the ledger stays append-only for the application.

-- A migration that waits on a lock should fail loudly instead of hanging the deploy.
SET LOCAL lock_timeout = '10s';

CREATE ROLE ledger_migration NOLOGIN;
GRANT ledger_migration TO CURRENT_USER;

-- The password comes from the environment through a Flyway placeholder; it is never committed.
CREATE ROLE ledger_app LOGIN PASSWORD '${app_password}';

-- Flyway created the schema and its history table as the bootstrap login. The schema goes to
-- ledger_migration, so later migrations can create tables in it. The history table stays with the
-- bootstrap login: Flyway keeps it open on a second connection during the migration, so changing
-- its owner here would wait on that lock forever. A grant is enough for ledger_migration to record
-- each migration.
ALTER SCHEMA ${flyway:defaultSchema} OWNER TO ledger_migration;
GRANT SELECT, INSERT, UPDATE, DELETE ON ${flyway:defaultSchema}.${flyway:table} TO ledger_migration;

-- Nothing in the default public schema is meant for the application.
REVOKE ALL ON SCHEMA public FROM PUBLIC;

REVOKE ALL ON SCHEMA ${flyway:defaultSchema} FROM PUBLIC;
GRANT USAGE ON SCHEMA ${flyway:defaultSchema} TO ledger_app;
ALTER ROLE ledger_app SET search_path = ${flyway:defaultSchema};

-- Every table and sequence that ledger_migration creates from now on is readable and insertable
-- by the application, and nothing more.
ALTER DEFAULT PRIVILEGES FOR ROLE ledger_migration IN SCHEMA ${flyway:defaultSchema}
    GRANT SELECT, INSERT ON TABLES TO ledger_app;
ALTER DEFAULT PRIVILEGES FOR ROLE ledger_migration IN SCHEMA ${flyway:defaultSchema}
    GRANT USAGE, SELECT ON SEQUENCES TO ledger_app;
