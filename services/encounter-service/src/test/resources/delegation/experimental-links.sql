CREATE TABLE encounter_service.experimental_delegation_links (
    encounter_id UUID PRIMARY KEY REFERENCES encounter_service.encounter_operations(encounter_id),
    player_id UUID NOT NULL,
    grant_id UUID NOT NULL UNIQUE,
    issuer TEXT NOT NULL,
    client_id TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL CHECK (expires_at > created_at),
    auth_state TEXT NOT NULL CHECK (auth_state IN ('ACTIVE', 'EXPIRED', 'AUTHORIZATION_REQUIRED', 'CLOSED'))
);

CREATE FUNCTION encounter_service.experimental_link_guard() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, encounter_service AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NOT EXISTS (SELECT 1 FROM encounter_service.encounter_operations
                       WHERE encounter_id = NEW.encounter_id AND player_id = NEW.player_id) THEN
            RAISE EXCEPTION 'Delegation player does not own reservation' USING ERRCODE = '23514';
        END IF;
    ELSE
        IF OLD.auth_state <> 'ACTIVE' AND NEW.auth_state = 'ACTIVE'
           OR OLD.auth_state = 'CLOSED' AND NEW.auth_state <> 'CLOSED' THEN
            RAISE EXCEPTION 'Delegation cannot be reopened' USING ERRCODE = '23514';
        END IF;
        IF NEW.auth_state = 'CLOSED' AND OLD.auth_state <> 'CLOSED' AND NOT EXISTS (
            SELECT 1 FROM encounter_service.encounters WHERE encounter_id=NEW.encounter_id
            AND player_id=NEW.player_id AND effects_status='RECONCILED') THEN
            RAISE EXCEPTION 'Delegation still has unreconciled work' USING ERRCODE = '23514';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER experimental_delegation_guard BEFORE INSERT OR UPDATE
ON encounter_service.experimental_delegation_links
FOR EACH ROW EXECUTE FUNCTION encounter_service.experimental_link_guard();

REVOKE ALL ON encounter_service.experimental_delegation_links FROM PUBLIC;
REVOKE ALL ON FUNCTION encounter_service.experimental_link_guard() FROM PUBLIC;
