-- Encounter service foundation (rules v1.0, sections 5, 6, 7 and 8.3).
-- Runtime privileges are deliberately narrow: results and settlement intents can only
-- be created through commit_encounter_result(); status columns follow guarded transitions.

GRANT USAGE ON SCHEMA encounter_service TO ${runtime-role};

-- Optional cache of Player's issuer/subject -> playerId mapping (Player stays authoritative).
CREATE TABLE encounter_service.player_bindings (
    oidc_issuer TEXT NOT NULL CHECK (length(btrim(oidc_issuer)) > 0),
    oidc_subject TEXT NOT NULL CHECK (length(btrim(oidc_subject)) > 0),
    player_id UUID NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (oidc_issuer, oidc_subject)
);
GRANT SELECT, INSERT ON encounter_service.player_bindings TO ${runtime-role};

-- Persisted draws. Jitters are hidden columns: they never appear in an OPEN public response.
CREATE TABLE encounter_service.sightings (
    sighting_id UUID PRIMARY KEY,
    player_id UUID NOT NULL,
    sighting_version INTEGER NOT NULL DEFAULT 1 CHECK (sighting_version >= 1),
    species_id UUID NOT NULL,
    rarity TEXT NOT NULL CHECK (rarity IN ('COMMON', 'UNCOMMON', 'RARE')),
    tier SMALLINT NOT NULL CHECK (tier BETWEEN 1 AND 3),
    rules_version TEXT NOT NULL CHECK (length(rules_version) BETWEEN 1 AND 256),
    content_version TEXT NOT NULL CHECK (length(content_version) BETWEEN 1 AND 256),
    jitter_force SMALLINT NOT NULL CHECK (jitter_force BETWEEN 0 AND 2),
    jitter_cunning SMALLINT NOT NULL CHECK (jitter_cunning BETWEEN 0 AND 2),
    jitter_empathy SMALLINT NOT NULL CHECK (jitter_empathy BETWEEN 0 AND 2),
    status TEXT NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'RESERVED', 'CONSUMED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
-- At most one live (unconsumed) sighting per player, so at most one OPEN sighting.
CREATE UNIQUE INDEX sightings_one_live_per_player
    ON encounter_service.sightings (player_id) WHERE status IN ('OPEN', 'RESERVED');
CREATE INDEX sightings_player_created ON encounter_service.sightings (player_id, created_at);

CREATE TABLE encounter_service.sighting_requests (
    player_id UUID NOT NULL,
    idempotency_key TEXT NOT NULL CHECK (idempotency_key ~ '^[A-Za-z0-9._:-]{1,128}$'),
    request_digest TEXT NOT NULL CHECK (request_digest ~ '^[0-9a-f]{64}$'),
    sighting_id UUID NOT NULL REFERENCES encounter_service.sightings (sighting_id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (player_id, idempotency_key)
);

-- One row per admission attempt (the HTTP operation resource).
CREATE TABLE encounter_service.encounter_operations (
    operation_id UUID PRIMARY KEY,
    player_id UUID NOT NULL,
    idempotency_key TEXT NOT NULL CHECK (idempotency_key ~ '^[A-Za-z0-9._:-]{1,128}$'),
    request_digest TEXT NOT NULL CHECK (request_digest ~ '^[0-9a-f]{64}$'),
    sighting_id UUID NOT NULL REFERENCES encounter_service.sightings (sighting_id),
    encounter_id UUID NOT NULL UNIQUE,
    status TEXT NOT NULL DEFAULT 'ADMISSION_PENDING' CHECK (status IN (
        'ADMISSION_PENDING', 'ADMISSION_REJECTED', 'RESOLVING', 'RESULT_RECORDED', 'RECONCILED', 'REQUIRES_REVIEW')),
    rejection_code TEXT CHECK (rejection_code IS NULL OR length(rejection_code) BETWEEN 1 AND 64),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT encounter_operations_key_unique UNIQUE (player_id, idempotency_key),
    CONSTRAINT encounter_operations_rejection_code CHECK ((status = 'ADMISSION_REJECTED') = (rejection_code IS NOT NULL))
);
-- The gameplay gate: one admitted encounter awaiting a durable result per player.
-- It releases the moment the operation reaches RESULT_RECORDED (or is rejected).
CREATE UNIQUE INDEX encounter_operations_gameplay_gate
    ON encounter_service.encounter_operations (player_id) WHERE status IN ('ADMISSION_PENDING', 'RESOLVING');

-- Monotone per-player resultSeq; only advanced inside commit_encounter_result().
CREATE TABLE encounter_service.player_result_counters (
    player_id UUID PRIMARY KEY,
    last_result_seq BIGINT NOT NULL CHECK (last_result_seq >= 0)
);

-- Immutable gameplay results. details holds every immutable fact (snapshots, draws including
-- hidden jitters, full calculation trace); only effects_status advances after commit.
CREATE TABLE encounter_service.encounters (
    encounter_id UUID PRIMARY KEY,
    operation_id UUID NOT NULL UNIQUE REFERENCES encounter_service.encounter_operations (operation_id),
    player_id UUID NOT NULL,
    sighting_id UUID NOT NULL UNIQUE REFERENCES encounter_service.sightings (sighting_id),
    result_seq BIGINT NOT NULL CHECK (result_seq >= 1),
    rules_version TEXT NOT NULL,
    content_version TEXT NOT NULL,
    policy_digest TEXT NOT NULL CHECK (policy_digest ~ '^[0-9a-f]{64}$'),
    result_digest TEXT NOT NULL CHECK (result_digest ~ '^[0-9a-f]{64}$'),
    tier SMALLINT NOT NULL CHECK (tier BETWEEN 1 AND 3),
    wild_species_id UUID NOT NULL,
    outcome TEXT NOT NULL CHECK (outcome IN ('FLAWLESS_ACCORD', 'ACCORD', 'TRUCE', 'REBUFF')),
    details JSONB NOT NULL CHECK (jsonb_typeof(details) = 'object'),
    effects_status TEXT NOT NULL DEFAULT 'PENDING' CHECK (effects_status IN ('PENDING', 'RECONCILED', 'REQUIRES_REVIEW')),
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT encounters_player_seq_unique UNIQUE (player_id, result_seq)
);
CREATE INDEX encounters_player_history ON encounter_service.encounters (player_id, recorded_at DESC, encounter_id DESC);

-- Durable Collection -> Player delivery intents, one per result, with stored receipts.
CREATE TABLE encounter_service.settlement_intents (
    encounter_id UUID PRIMARY KEY REFERENCES encounter_service.encounters (encounter_id),
    player_id UUID NOT NULL,
    result_seq BIGINT NOT NULL CHECK (result_seq >= 1),
    capture_command JSONB NOT NULL,
    collection_receipt JSONB,
    collection_receipt_digest TEXT CHECK (collection_receipt_digest IS NULL OR collection_receipt_digest ~ '^[0-9a-f]{64}$'),
    standing_command JSONB,
    standing_receipt JSONB,
    status TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'RECONCILED', 'REQUIRES_REVIEW')),
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    lease_until TIMESTAMPTZ,
    lease_id UUID,
    last_error_code TEXT CHECK (last_error_code IS NULL OR length(last_error_code) <= 64),
    CONSTRAINT settlement_intents_lease_pair CHECK ((lease_until IS NULL) = (lease_id IS NULL)),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT settlement_intents_player_seq_unique UNIQUE (player_id, result_seq),
    CONSTRAINT settlement_intents_receipt_pair CHECK ((collection_receipt IS NULL) = (collection_receipt_digest IS NULL)),
    CONSTRAINT settlement_intents_standing_needs_collection CHECK (standing_receipt IS NULL OR collection_receipt IS NOT NULL),
    CONSTRAINT settlement_intents_reconciled_complete CHECK (status <> 'RECONCILED'
        OR (collection_receipt IS NOT NULL AND standing_receipt IS NOT NULL))
);
CREATE INDEX settlement_intents_due ON encounter_service.settlement_intents (next_attempt_at, player_id, result_seq)
    WHERE status = 'PENDING';

-- ---------------------------------------------------------------------------
-- Transition guards
-- ---------------------------------------------------------------------------

CREATE FUNCTION encounter_service.guard_sighting_update() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, pg_temp AS $$
BEGIN
    IF NEW.sighting_id <> OLD.sighting_id OR NEW.player_id <> OLD.player_id
        OR NEW.sighting_version <> OLD.sighting_version OR NEW.species_id <> OLD.species_id
        OR NEW.rarity <> OLD.rarity OR NEW.tier <> OLD.tier OR NEW.rules_version <> OLD.rules_version
        OR NEW.content_version <> OLD.content_version OR NEW.jitter_force <> OLD.jitter_force
        OR NEW.jitter_cunning <> OLD.jitter_cunning OR NEW.jitter_empathy <> OLD.jitter_empathy
        OR NEW.created_at <> OLD.created_at THEN
        RAISE EXCEPTION 'SIGHTING_DRAWS_ARE_IMMUTABLE' USING ERRCODE = 'P2001';
    END IF;
    IF NOT ((OLD.status = 'OPEN' AND NEW.status = 'RESERVED')
         OR (OLD.status = 'RESERVED' AND NEW.status IN ('OPEN', 'CONSUMED'))
         OR OLD.status = NEW.status) THEN
        RAISE EXCEPTION 'INVALID_SIGHTING_TRANSITION' USING ERRCODE = 'P2002';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER sightings_guard BEFORE UPDATE ON encounter_service.sightings
    FOR EACH ROW EXECUTE FUNCTION encounter_service.guard_sighting_update();

CREATE FUNCTION encounter_service.reject_delete() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, pg_temp AS $$
BEGIN
    RAISE EXCEPTION 'ROWS_ARE_RETAINED' USING ERRCODE = 'P2003';
END;
$$;
CREATE TRIGGER sightings_no_delete BEFORE DELETE ON encounter_service.sightings
    FOR EACH ROW EXECUTE FUNCTION encounter_service.reject_delete();
CREATE TRIGGER operations_no_delete BEFORE DELETE ON encounter_service.encounter_operations
    FOR EACH ROW EXECUTE FUNCTION encounter_service.reject_delete();
CREATE TRIGGER encounters_no_delete BEFORE DELETE ON encounter_service.encounters
    FOR EACH ROW EXECUTE FUNCTION encounter_service.reject_delete();
CREATE TRIGGER intents_no_delete BEFORE DELETE ON encounter_service.settlement_intents
    FOR EACH ROW EXECUTE FUNCTION encounter_service.reject_delete();

CREATE FUNCTION encounter_service.guard_operation_update() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE v_effects TEXT;
BEGIN
    IF NEW.operation_id <> OLD.operation_id OR NEW.player_id <> OLD.player_id
        OR NEW.idempotency_key <> OLD.idempotency_key OR NEW.request_digest <> OLD.request_digest
        OR NEW.sighting_id <> OLD.sighting_id OR NEW.encounter_id <> OLD.encounter_id
        OR NEW.created_at <> OLD.created_at THEN
        RAISE EXCEPTION 'OPERATION_BINDING_IS_IMMUTABLE' USING ERRCODE = 'P2004';
    END IF;
    IF NEW.status = OLD.status THEN
        RETURN NEW;
    END IF;
    IF OLD.status = 'ADMISSION_PENDING' AND NEW.status IN ('RESOLVING', 'ADMISSION_REJECTED') THEN
        RETURN NEW;
    END IF;
    IF OLD.status = 'RESOLVING' AND NEW.status = 'ADMISSION_REJECTED' THEN
        RETURN NEW;
    END IF;
    -- A result may only be recorded when the immutable result row really exists.
    IF OLD.status = 'RESOLVING' AND NEW.status = 'RESULT_RECORDED' THEN
        IF NOT EXISTS (SELECT 1 FROM encounter_service.encounters e
                WHERE e.operation_id = NEW.operation_id AND e.encounter_id = NEW.encounter_id
                AND e.player_id = NEW.player_id) THEN
            RAISE EXCEPTION 'RESULT_NOT_COMMITTED' USING ERRCODE = 'P2005';
        END IF;
        RETURN NEW;
    END IF;
    IF OLD.status IN ('RESULT_RECORDED', 'REQUIRES_REVIEW') AND NEW.status IN ('RECONCILED', 'REQUIRES_REVIEW') THEN
        SELECT e.effects_status INTO v_effects FROM encounter_service.encounters e WHERE e.operation_id = NEW.operation_id;
        IF v_effects IS DISTINCT FROM NEW.status THEN
            RAISE EXCEPTION 'EFFECTS_STATUS_MISMATCH' USING ERRCODE = 'P2005';
        END IF;
        RETURN NEW;
    END IF;
    RAISE EXCEPTION 'INVALID_OPERATION_TRANSITION' USING ERRCODE = 'P2002';
END;
$$;
CREATE TRIGGER operations_guard BEFORE UPDATE ON encounter_service.encounter_operations
    FOR EACH ROW EXECUTE FUNCTION encounter_service.guard_operation_update();

-- Rejects fake RESOLVED rows: even a privileged insert needs a RESOLVING operation and the next sequence.
CREATE FUNCTION encounter_service.guard_encounter_insert() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE v_last BIGINT;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM encounter_service.encounter_operations o
            WHERE o.operation_id = NEW.operation_id AND o.encounter_id = NEW.encounter_id
            AND o.player_id = NEW.player_id AND o.sighting_id = NEW.sighting_id AND o.status = 'RESOLVING') THEN
        RAISE EXCEPTION 'NO_RESOLVING_OPERATION' USING ERRCODE = 'P2006';
    END IF;
    SELECT last_result_seq INTO v_last FROM encounter_service.player_result_counters WHERE player_id = NEW.player_id;
    IF NEW.result_seq IS DISTINCT FROM v_last THEN
        RAISE EXCEPTION 'RESULT_SEQUENCE_NOT_RESERVED' USING ERRCODE = 'P2007';
    END IF;
    IF NEW.effects_status <> 'PENDING' THEN
        RAISE EXCEPTION 'NEW_RESULTS_START_PENDING' USING ERRCODE = 'P2007';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER encounters_insert_guard BEFORE INSERT ON encounter_service.encounters
    FOR EACH ROW EXECUTE FUNCTION encounter_service.guard_encounter_insert();

CREATE FUNCTION encounter_service.guard_encounter_update() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, pg_temp AS $$
BEGIN
    IF NEW.encounter_id <> OLD.encounter_id OR NEW.operation_id <> OLD.operation_id
        OR NEW.player_id <> OLD.player_id OR NEW.sighting_id <> OLD.sighting_id
        OR NEW.result_seq <> OLD.result_seq OR NEW.rules_version <> OLD.rules_version
        OR NEW.content_version <> OLD.content_version OR NEW.policy_digest <> OLD.policy_digest
        OR NEW.result_digest <> OLD.result_digest OR NEW.tier <> OLD.tier
        OR NEW.wild_species_id <> OLD.wild_species_id OR NEW.outcome <> OLD.outcome
        OR NEW.details <> OLD.details OR NEW.recorded_at <> OLD.recorded_at THEN
        RAISE EXCEPTION 'RESULTS_ARE_IMMUTABLE' USING ERRCODE = 'P2008';
    END IF;
    IF OLD.effects_status = 'RECONCILED' AND NEW.effects_status <> 'RECONCILED' THEN
        RAISE EXCEPTION 'RECONCILED_IS_FINAL' USING ERRCODE = 'P2009';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER encounters_update_guard BEFORE UPDATE ON encounter_service.encounters
    FOR EACH ROW EXECUTE FUNCTION encounter_service.guard_encounter_update();

CREATE FUNCTION encounter_service.guard_intent_update() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, pg_temp AS $$
BEGIN
    IF NEW.encounter_id <> OLD.encounter_id OR NEW.player_id <> OLD.player_id
        OR NEW.result_seq <> OLD.result_seq OR NEW.capture_command <> OLD.capture_command
        OR NEW.created_at <> OLD.created_at THEN
        RAISE EXCEPTION 'INTENT_BINDING_IS_IMMUTABLE' USING ERRCODE = 'P2010';
    END IF;
    IF OLD.collection_receipt IS NOT NULL AND (NEW.collection_receipt IS DISTINCT FROM OLD.collection_receipt
        OR NEW.collection_receipt_digest IS DISTINCT FROM OLD.collection_receipt_digest) THEN
        RAISE EXCEPTION 'RECEIPTS_ARE_IMMUTABLE' USING ERRCODE = 'P2010';
    END IF;
    IF OLD.standing_command IS NOT NULL AND NEW.standing_command IS DISTINCT FROM OLD.standing_command THEN
        RAISE EXCEPTION 'RECEIPTS_ARE_IMMUTABLE' USING ERRCODE = 'P2010';
    END IF;
    IF OLD.standing_receipt IS NOT NULL AND NEW.standing_receipt IS DISTINCT FROM OLD.standing_receipt THEN
        RAISE EXCEPTION 'RECEIPTS_ARE_IMMUTABLE' USING ERRCODE = 'P2010';
    END IF;
    IF OLD.status = 'RECONCILED' AND NEW.status <> 'RECONCILED' THEN
        RAISE EXCEPTION 'RECONCILED_IS_FINAL' USING ERRCODE = 'P2009';
    END IF;
    IF OLD.status = 'REQUIRES_REVIEW' AND NEW.status = 'PENDING' THEN
        RAISE EXCEPTION 'REVIEW_IS_NOT_BLINDLY_RETRIED' USING ERRCODE = 'P2009';
    END IF;
    NEW.updated_at := clock_timestamp();
    RETURN NEW;
END;
$$;
CREATE TRIGGER intents_update_guard BEFORE UPDATE ON encounter_service.settlement_intents
    FOR EACH ROW EXECUTE FUNCTION encounter_service.guard_intent_update();

-- Receipt-derived projection: advances effects_status and the operation, never the result facts.
CREATE FUNCTION encounter_service.sync_effects_status() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
BEGIN
    IF NEW.status <> OLD.status THEN
        UPDATE encounter_service.encounters SET effects_status = NEW.status WHERE encounter_id = NEW.encounter_id;
        IF NEW.status IN ('RECONCILED', 'REQUIRES_REVIEW') THEN
            UPDATE encounter_service.encounter_operations SET status = NEW.status, updated_at = clock_timestamp()
                WHERE encounter_id = NEW.encounter_id AND status IN ('RESULT_RECORDED', 'REQUIRES_REVIEW');
        END IF;
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER intents_sync_effects AFTER UPDATE ON encounter_service.settlement_intents
    FOR EACH ROW EXECUTE FUNCTION encounter_service.sync_effects_status();

-- ---------------------------------------------------------------------------
-- E1: atomically commit the immutable result, next resultSeq and Collection delivery intent,
-- consume the sighting and release the gameplay gate (operation -> RESULT_RECORDED).
-- ---------------------------------------------------------------------------
CREATE FUNCTION encounter_service.commit_encounter_result(
    p_operation UUID, p_player UUID, p_encounter UUID, p_sighting UUID,
    p_rules_version TEXT, p_content_version TEXT, p_policy_digest TEXT, p_result_digest TEXT,
    p_tier INTEGER, p_wild_species UUID, p_outcome TEXT, p_details JSONB)
RETURNS TABLE (out_result_seq BIGINT, out_recorded_at TIMESTAMPTZ, out_created BOOLEAN)
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    v_op encounter_service.encounter_operations%ROWTYPE;
    v_seq BIGINT;
    v_existing encounter_service.encounters%ROWTYPE;
    v_recorded TIMESTAMPTZ := clock_timestamp();
BEGIN
    SELECT * INTO v_op FROM encounter_service.encounter_operations WHERE operation_id = p_operation FOR UPDATE;
    IF NOT FOUND OR v_op.player_id <> p_player OR v_op.encounter_id <> p_encounter OR v_op.sighting_id <> p_sighting THEN
        RAISE EXCEPTION 'OPERATION_NOT_FOUND' USING ERRCODE = 'P2011';
    END IF;
    SELECT * INTO v_existing FROM encounter_service.encounters WHERE operation_id = p_operation;
    IF FOUND THEN
        IF v_existing.result_digest <> p_result_digest THEN
            RAISE EXCEPTION 'RESULT_CONFLICT' USING ERRCODE = 'P2012';
        END IF;
        RETURN QUERY SELECT v_existing.result_seq, v_existing.recorded_at, false;
        RETURN;
    END IF;
    IF v_op.status <> 'RESOLVING' THEN
        RAISE EXCEPTION 'OPERATION_NOT_RESOLVING' USING ERRCODE = 'P2013';
    END IF;
    IF p_outcome IS NULL OR p_outcome NOT IN ('FLAWLESS_ACCORD', 'ACCORD', 'TRUCE', 'REBUFF') THEN
        RAISE EXCEPTION 'INVALID_OUTCOME' USING ERRCODE = 'P2014';
    END IF;

    INSERT INTO encounter_service.player_result_counters (player_id, last_result_seq) VALUES (p_player, 0)
        ON CONFLICT (player_id) DO NOTHING;
    SELECT c.last_result_seq + 1 INTO v_seq FROM encounter_service.player_result_counters c
        WHERE c.player_id = p_player FOR UPDATE;
    UPDATE encounter_service.player_result_counters SET last_result_seq = v_seq WHERE player_id = p_player;

    INSERT INTO encounter_service.encounters (encounter_id, operation_id, player_id, sighting_id, result_seq,
            rules_version, content_version, policy_digest, result_digest, tier, wild_species_id, outcome,
            details, recorded_at)
        VALUES (p_encounter, p_operation, p_player, p_sighting, v_seq,
            p_rules_version, p_content_version, p_policy_digest, p_result_digest, p_tier, p_wild_species,
            p_outcome, p_details, v_recorded);
    INSERT INTO encounter_service.settlement_intents (encounter_id, player_id, result_seq, capture_command)
        VALUES (p_encounter, p_player, v_seq, jsonb_build_object(
            'playerId', p_player, 'encounterId', p_encounter, 'resultSeq', v_seq::text,
            'resultDigest', p_result_digest, 'rulesVersion', p_rules_version, 'policyDigest', p_policy_digest,
            'outcome', p_outcome, 'tier', p_tier, 'speciesId', p_wild_species));
    UPDATE encounter_service.sightings SET status = 'CONSUMED', updated_at = v_recorded
        WHERE sighting_id = p_sighting AND status = 'RESERVED';
    IF NOT FOUND THEN
        RAISE EXCEPTION 'SIGHTING_NOT_RESERVED' USING ERRCODE = 'P2015';
    END IF;
    UPDATE encounter_service.encounter_operations SET status = 'RESULT_RECORDED', updated_at = v_recorded
        WHERE operation_id = p_operation;
    RETURN QUERY SELECT v_seq, v_recorded, true;
END;
$$;

REVOKE ALL ON FUNCTION encounter_service.commit_encounter_result(UUID, UUID, UUID, UUID, TEXT, TEXT, TEXT, TEXT,
    INTEGER, UUID, TEXT, JSONB) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION encounter_service.commit_encounter_result(UUID, UUID, UUID, UUID, TEXT, TEXT, TEXT, TEXT,
    INTEGER, UUID, TEXT, JSONB) TO ${runtime-role};

-- ---------------------------------------------------------------------------
-- Runtime grants
-- ---------------------------------------------------------------------------
GRANT SELECT, INSERT ON encounter_service.sightings TO ${runtime-role};
GRANT UPDATE (status, updated_at) ON encounter_service.sightings TO ${runtime-role};
GRANT SELECT, INSERT ON encounter_service.sighting_requests TO ${runtime-role};
GRANT SELECT, INSERT ON encounter_service.encounter_operations TO ${runtime-role};
GRANT UPDATE (status, rejection_code, updated_at) ON encounter_service.encounter_operations TO ${runtime-role};
GRANT SELECT ON encounter_service.player_result_counters TO ${runtime-role};
GRANT SELECT ON encounter_service.encounters TO ${runtime-role};
GRANT SELECT ON encounter_service.settlement_intents TO ${runtime-role};
GRANT UPDATE (collection_receipt, collection_receipt_digest, standing_command, standing_receipt, status,
    attempts, next_attempt_at, lease_until, lease_id, last_error_code, updated_at)
    ON encounter_service.settlement_intents TO ${runtime-role};
