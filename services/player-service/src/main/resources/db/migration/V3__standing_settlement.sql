ALTER TABLE player_service.player_state
    ADD COLUMN applied_result_seq NUMERIC NOT NULL DEFAULT 0
        CHECK (applied_result_seq >= 0 AND applied_result_seq = trunc(applied_result_seq)
               AND applied_result_seq <> 'NaN'::numeric AND applied_result_seq <> 'Infinity'::numeric),
    ADD COLUMN progression_version UUID NOT NULL DEFAULT gen_random_uuid();

CREATE TABLE player_service.standing_receipts (
    encounter_id UUID PRIMARY KEY,
    player_id UUID NOT NULL REFERENCES player_service.players(player_id),
    result_seq NUMERIC NOT NULL CHECK (result_seq > 0 AND result_seq = trunc(result_seq)
        AND result_seq <> 'NaN'::numeric AND result_seq <> 'Infinity'::numeric),
    collection_receipt_id UUID NOT NULL UNIQUE,
    entitlement_id UUID NOT NULL UNIQUE,
    request_digest TEXT NOT NULL CHECK (request_digest ~ '^[0-9a-f]{64}$'),
    command JSONB NOT NULL,
    receipt JSONB NOT NULL,
    UNIQUE (player_id, result_seq)
);
GRANT SELECT ON player_service.standing_receipts TO ${runtime-role};

CREATE FUNCTION player_service.settle_standing(
    p_command JSONB, p_request_digest TEXT, p_bonus INTEGER, p_entitlement_id UUID
) RETURNS JSONB
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    v_player UUID := (p_command->>'playerId')::uuid;
    v_encounter UUID := (p_command->>'encounterId')::uuid;
    v_seq NUMERIC := (p_command->>'resultSeq')::numeric;
    v_tier INTEGER := (p_command->>'tier')::integer;
    v_outcome TEXT := p_command->>'outcome';
    v_existing player_service.standing_receipts%ROWTYPE;
    v_state player_service.player_state%ROWTYPE;
    v_base INTEGER;
    v_after NUMERIC;
    v_version UUID := gen_random_uuid();
    v_receipt JSONB;
BEGIN
    SELECT * INTO v_existing FROM player_service.standing_receipts WHERE encounter_id = v_encounter;
    IF FOUND THEN
        IF v_existing.command <> p_command OR v_existing.request_digest <> p_request_digest THEN
            RAISE EXCEPTION 'KEY_CONFLICT' USING ERRCODE = 'P1001';
        END IF;
        RETURN jsonb_build_object('created', false, 'receipt', v_existing.receipt);
    END IF;
    IF v_tier IS NULL OR v_tier NOT BETWEEN 1 AND 3 OR p_bonus NOT IN (0,5) OR p_bonus IS NULL
        OR v_outcome IS NULL OR v_outcome NOT IN ('ACCORD','FLAWLESS_ACCORD','TRUCE','REBUFF')
        OR v_seq IS NULL OR v_seq < 1 OR v_seq <> trunc(v_seq)
        OR v_seq IN ('NaN'::numeric, 'Infinity'::numeric)
        OR p_request_digest IS NULL OR p_request_digest !~ '^[0-9a-f]{64}$'
        OR p_entitlement_id IS NULL OR (v_outcome IN ('TRUCE','REBUFF') AND p_bonus <> 0) THEN
        RAISE EXCEPTION 'INVALID_REQUEST' USING ERRCODE = 'P1004';
    END IF;
    SELECT * INTO v_state FROM player_service.player_state WHERE player_id = v_player FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'NOT_READY' USING ERRCODE = 'P1003'; END IF;
    -- A concurrent retry may have committed while this transaction waited for the player lock.
    SELECT * INTO v_existing FROM player_service.standing_receipts WHERE encounter_id = v_encounter;
    IF FOUND THEN
        IF v_existing.command <> p_command OR v_existing.request_digest <> p_request_digest THEN
            RAISE EXCEPTION 'KEY_CONFLICT' USING ERRCODE = 'P1001';
        END IF;
        RETURN jsonb_build_object('created', false, 'receipt', v_existing.receipt);
    END IF;
    IF v_seq <> v_state.applied_result_seq + 1 THEN
        IF v_seq <= v_state.applied_result_seq THEN
            RAISE EXCEPTION 'KEY_CONFLICT' USING ERRCODE = 'P1001';
        END IF;
        RAISE EXCEPTION 'SEQUENCE_GAP' USING ERRCODE = 'P1002';
    END IF;
    v_base := CASE v_outcome WHEN 'FLAWLESS_ACCORD' THEN 15 * v_tier
        WHEN 'ACCORD' THEN 10 * v_tier WHEN 'TRUCE' THEN 3 * v_tier ELSE 0 END;
    v_after := v_state.standing + v_base + p_bonus;
    v_receipt := jsonb_build_object(
        'receiptId', gen_random_uuid(), 'playerId', v_player, 'encounterId', v_encounter,
        'resultSeq', v_seq::text, 'resultDigest', p_command->>'resultDigest',
        'collectionReceiptId', p_command->>'collectionReceiptId',
        'collectionReceiptDigest', p_command->>'collectionReceiptDigest',
        'entitlementId', p_entitlement_id, 'baseStanding', v_base::text,
        'bonusStanding', p_bonus::text, 'totalStanding', (v_base + p_bonus)::text,
        'standingBefore', trunc(v_state.standing)::text, 'standingAfter', trunc(v_after)::text,
        'rankAfter', CASE WHEN v_after >= 120 THEN 3 WHEN v_after >= 30 THEN 2 ELSE 1 END,
        'progressionVersion', v_version,
        'committedAt', to_char(clock_timestamp() AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"'));
    INSERT INTO player_service.standing_receipts
        (encounter_id, player_id, result_seq, collection_receipt_id, entitlement_id, request_digest, command, receipt)
        VALUES (v_encounter, v_player, v_seq, (p_command->>'collectionReceiptId')::uuid,
            p_entitlement_id, p_request_digest, p_command, v_receipt);
    UPDATE player_service.player_state SET standing = v_after, applied_result_seq = v_seq,
        progression_version = v_version, updated_at = CURRENT_TIMESTAMP WHERE player_id = v_player;
    RETURN jsonb_build_object('created', true, 'receipt', v_receipt);
EXCEPTION WHEN unique_violation THEN
    RAISE EXCEPTION 'KEY_CONFLICT' USING ERRCODE = 'P1001';
END;
$$;
REVOKE ALL ON FUNCTION player_service.settle_standing(JSONB,TEXT,INTEGER,UUID) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION player_service.settle_standing(JSONB,TEXT,INTEGER,UUID) TO ${runtime-role};
