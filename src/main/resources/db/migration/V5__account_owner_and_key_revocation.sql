-- Who owns each customer account, and revocation of API keys (issue #15; threat T4).
--
-- Runs as ledger_migration. The application gets UPDATE on client.revoked_at alone; it still can neither
-- change nor delete an account, so an account never changes hands.

-- Accounts opened before authentication existed have no owner and would fail this constraint. That only
-- happens in a development database from before any release: recreate it.
ALTER TABLE account
    ADD COLUMN owner_client_id UUID REFERENCES client (id),
    ADD CONSTRAINT account_only_customers_have_an_owner CHECK ((type = 'CUSTOMER') = (owner_client_id IS NOT NULL));

GRANT UPDATE (revoked_at) ON client TO ledger_app;

-- The grant lets the application set revoked_at, but a revocation is final: clearing or moving it would
-- bring a dead key back to life or rewrite when it died. The database repeats the rule for any caller that
-- skips the domain.
CREATE FUNCTION client_revocation_is_final() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    IF OLD.revoked_at IS NOT NULL AND NEW.revoked_at IS DISTINCT FROM OLD.revoked_at THEN
        RAISE EXCEPTION 'A revoked API key stays revoked' USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER client_revocation_is_final
    BEFORE UPDATE OF revoked_at ON client
    FOR EACH ROW EXECUTE FUNCTION client_revocation_is_final();
