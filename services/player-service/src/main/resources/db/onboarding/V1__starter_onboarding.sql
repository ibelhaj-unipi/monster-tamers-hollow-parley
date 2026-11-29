CREATE TABLE player_service.starter_onboarding (
    player_id UUID PRIMARY KEY REFERENCES player_service.players(player_id),
    grant_id UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    rules_version TEXT NOT NULL,
    policy_digest TEXT NOT NULL CHECK (policy_digest ~ '^[0-9a-f]{64}$'),
    receipt_id UUID UNIQUE,
    receipt JSONB,
    requested_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ,
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    lease_until TIMESTAMPTZ,
    CHECK ((receipt IS NULL AND receipt_id IS NULL AND completed_at IS NULL)
        OR (receipt IS NOT NULL AND receipt_id IS NOT NULL AND completed_at IS NOT NULL))
);
CREATE TABLE player_service.onboarding_requests (
    player_id UUID NOT NULL REFERENCES player_service.starter_onboarding(player_id),
    request_key TEXT NOT NULL CHECK (request_key ~ '^[A-Za-z0-9._:-]{1,128}$'),
    rules_version TEXT NOT NULL,
    PRIMARY KEY (player_id, request_key)
);
CREATE INDEX onboarding_pending ON player_service.starter_onboarding(next_attempt_at) WHERE receipt IS NULL;
GRANT SELECT ON player_service.starter_onboarding TO ${runtime-role};

CREATE FUNCTION player_service.start_onboarding(p_player UUID, p_key TEXT, p_rules TEXT)
RETURNS UUID LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE v_charter TEXT; v_rules TEXT; v_intent player_service.starter_onboarding%ROWTYPE;
BEGIN
    IF p_key IS NULL OR p_key !~ '^[A-Za-z0-9._:-]{1,128}$' OR p_rules IS NULL OR length(p_rules) NOT BETWEEN 1 AND 256 THEN
        RAISE EXCEPTION 'INVALID_REQUEST' USING ERRCODE = 'P1100';
    END IF;
    SELECT charter INTO v_charter FROM player_service.player_state WHERE player_id=p_player FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'RESOURCE_NOT_FOUND' USING ERRCODE='P1104'; END IF;
    SELECT rules_version INTO v_rules FROM player_service.onboarding_requests WHERE player_id=p_player AND request_key=p_key;
    IF FOUND AND v_rules <> p_rules THEN RAISE EXCEPTION 'KEY_CONFLICT' USING ERRCODE='P1109'; END IF;
    SELECT * INTO v_intent FROM player_service.starter_onboarding WHERE player_id=p_player;
    IF FOUND THEN
        IF v_intent.rules_version <> p_rules THEN RAISE EXCEPTION 'KEY_CONFLICT' USING ERRCODE='P1109'; END IF;
    ELSE
        IF v_charter IS NULL THEN RAISE EXCEPTION 'NOT_READY' USING ERRCODE='P1122'; END IF;
        IF p_rules <> 'v1.0' THEN RAISE EXCEPTION 'RULESET_MISMATCH' USING ERRCODE='P1110'; END IF;
        INSERT INTO player_service.starter_onboarding(player_id,rules_version,policy_digest)
            VALUES(p_player,p_rules,'74b5c2155886f520e9dd24b5ae1dba9681386d521d46425f961a0ebfc5d7c586') RETURNING * INTO v_intent;
    END IF;
    INSERT INTO player_service.onboarding_requests VALUES(p_player,p_key,p_rules) ON CONFLICT DO NOTHING;
    RETURN v_intent.grant_id;
END;
$$;

CREATE FUNCTION player_service.claim_onboarding(p_limit INTEGER)
RETURNS SETOF player_service.starter_onboarding LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
BEGIN
    IF p_limit IS NULL OR p_limit NOT BETWEEN 1 AND 25 THEN RAISE EXCEPTION 'INVALID_REQUEST' USING ERRCODE='P1100'; END IF;
    RETURN QUERY UPDATE player_service.starter_onboarding o SET lease_until=clock_timestamp()+interval '30 seconds', attempts=LEAST(o.attempts+1,1000000)
        FROM (SELECT player_id FROM player_service.starter_onboarding WHERE receipt IS NULL
            AND next_attempt_at <= clock_timestamp() AND (lease_until IS NULL OR lease_until <= clock_timestamp())
            ORDER BY next_attempt_at,player_id FOR UPDATE SKIP LOCKED LIMIT p_limit) due
        WHERE o.player_id=due.player_id RETURNING o.*;
END;
$$;

CREATE FUNCTION player_service.defer_onboarding(p_player UUID,p_grant UUID)
RETURNS VOID LANGUAGE sql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
    UPDATE player_service.starter_onboarding SET lease_until=NULL,
        next_attempt_at=clock_timestamp()+make_interval(secs=>LEAST(300,5*power(2,LEAST(GREATEST(attempts-1,0),6))))
        WHERE player_id=p_player AND grant_id=p_grant AND receipt IS NULL;
$$;

CREATE FUNCTION player_service.complete_onboarding(p_player UUID,p_grant UUID,p_receipt JSONB)
RETURNS VOID LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE v player_service.starter_onboarding%ROWTYPE;
BEGIN
    SELECT * INTO v FROM player_service.starter_onboarding WHERE player_id=p_player FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'RESOURCE_NOT_FOUND' USING ERRCODE='P1104'; END IF;
    IF v.grant_id <> p_grant OR p_receipt IS NULL OR jsonb_typeof(p_receipt) <> 'object'
        OR (p_receipt->>'playerId') IS DISTINCT FROM p_player::text
        OR (p_receipt->>'grantId') IS DISTINCT FROM p_grant::text
        OR (p_receipt->>'rulesVersion') IS DISTINCT FROM v.rules_version
        OR (p_receipt->>'starterPolicyDigest') IS DISTINCT FROM v.policy_digest
        OR nullif(p_receipt->>'receiptId','') IS NULL OR nullif(p_receipt->>'committedAt','') IS NULL
        OR nullif(btrim(p_receipt->>'collectionVersion'),'') IS NULL
        OR jsonb_typeof(p_receipt->'starters') IS DISTINCT FROM 'array' THEN
        RAISE EXCEPTION 'KEY_CONFLICT' USING ERRCODE='P1109';
    END IF;
    IF jsonb_array_length(p_receipt->'starters') <> 3 OR NOT ((p_receipt->'starters') @>
        '[{"species":"Mossgrum","initialBond":1},{"species":"Quillwick","initialBond":1},{"species":"Glimmoth","initialBond":1}]'::jsonb) THEN
        RAISE EXCEPTION 'KEY_CONFLICT' USING ERRCODE='P1109';
    END IF;
    IF v.receipt IS NOT NULL THEN
        IF v.receipt <> p_receipt THEN RAISE EXCEPTION 'KEY_CONFLICT' USING ERRCODE='P1109'; END IF;
        RETURN;
    END IF;
    UPDATE player_service.starter_onboarding SET receipt_id=(p_receipt->>'receiptId')::uuid,
        receipt=p_receipt,completed_at=clock_timestamp(),lease_until=NULL WHERE player_id=p_player;
EXCEPTION WHEN unique_violation OR invalid_text_representation THEN
    RAISE EXCEPTION 'KEY_CONFLICT' USING ERRCODE='P1109';
END;
$$;

REVOKE ALL ON FUNCTION player_service.start_onboarding(UUID,TEXT,TEXT) FROM PUBLIC;
REVOKE ALL ON FUNCTION player_service.claim_onboarding(INTEGER) FROM PUBLIC;
REVOKE ALL ON FUNCTION player_service.defer_onboarding(UUID,UUID) FROM PUBLIC;
REVOKE ALL ON FUNCTION player_service.complete_onboarding(UUID,UUID,JSONB) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION player_service.start_onboarding(UUID,TEXT,TEXT),
    player_service.claim_onboarding(INTEGER),player_service.defer_onboarding(UUID,UUID),
    player_service.complete_onboarding(UUID,UUID,JSONB) TO ${runtime-role};
