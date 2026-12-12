-- The immutable ledger also provides the per-player high-water mark via the unique index.
CREATE TABLE collection_service.capture_receipt (
    encounter_id UUID PRIMARY KEY,
    player_id UUID NOT NULL,
    result_seq NUMERIC(128,0) NOT NULL CHECK (result_seq > 0),
    receipt_id UUID NOT NULL UNIQUE,
    entitlement_id UUID NOT NULL UNIQUE,
    command JSONB NOT NULL,
    receipt JSONB NOT NULL,
    UNIQUE (player_id, result_seq)
);

-- A durable receipt-available event for reconciliation. Consumers fetch the referenced receipt.
CREATE TABLE collection_service.capture_outbox (
    receipt_id UUID PRIMARY KEY REFERENCES collection_service.capture_receipt(receipt_id),
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);

REVOKE ALL ON collection_service.capture_receipt, collection_service.capture_outbox FROM ${runtime-role};
GRANT SELECT ON collection_service.capture_receipt, collection_service.capture_outbox TO ${runtime-role};

CREATE FUNCTION collection_service.settle_capture(cmd JSONB, expected_rules TEXT, expected_policy TEXT)
RETURNS JSONB LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    player UUID := (cmd->>'playerId')::uuid;
    encounter UUID := (cmd->>'encounterId')::uuid;
    species UUID := (cmd->>'speciesId')::uuid;
    seq NUMERIC := (cmd->>'resultSeq')::numeric;
    previous NUMERIC;
    existing collection_service.capture_receipt%ROWTYPE;
    before_bond INTEGER;
    after_bond INTEGER;
    decision TEXT := 'NO_CAPTURE';
    receipt_key UUID := gen_random_uuid();
    entitlement_key UUID := gen_random_uuid();
    result JSONB;
BEGIN
    -- Fixed lock order. Separate namespaces protect the encounter binding and player sequence,
    -- even when the first receipt and the first owned species do not exist yet.
    PERFORM pg_advisory_xact_lock(1, hashtext(encounter::text));
    SELECT * INTO existing FROM collection_service.capture_receipt WHERE encounter_id = encounter;
    IF FOUND THEN
        IF existing.command <> cmd THEN
            RETURN jsonb_build_object('error', 'KEY_CONFLICT');
        END IF;
        RETURN jsonb_build_object('created', false, 'receipt', existing.receipt);
    END IF;
    IF cmd->>'rulesVersion' IS DISTINCT FROM expected_rules OR cmd->>'policyDigest' IS DISTINCT FROM expected_policy THEN
        RETURN jsonb_build_object('error', 'RULESET_MISMATCH');
    END IF;
    IF player IS NULL OR encounter IS NULL OR species IS NULL OR seq IS NULL
        OR cmd->>'resultSeq' !~ '^[1-9][0-9]{0,127}$'
        OR coalesce(cmd->>'tier', '') NOT IN ('1','2','3')
        OR coalesce(cmd->>'outcome', '') NOT IN ('ACCORD','FLAWLESS_ACCORD','TRUCE','REBUFF')
        OR coalesce(cmd->>'resultDigest', '') !~ '^[0-9a-f]{64}$' THEN
        RETURN jsonb_build_object('error', 'INVALID_REQUEST');
    END IF;

    PERFORM pg_advisory_xact_lock(2, hashtext(player::text));
    SELECT coalesce(max(result_seq), 0) INTO previous
        FROM collection_service.capture_receipt WHERE player_id = player;
    IF seq > previous + 1 THEN
        RETURN jsonb_build_object('error', 'SEQUENCE_GAP');
    ELSIF seq <= previous THEN
        RETURN jsonb_build_object('error', 'KEY_CONFLICT');
    END IF;
    IF NOT EXISTS (SELECT 1 FROM collection_service.species AS catalogue WHERE catalogue.id = species) THEN
        RETURN jsonb_build_object('error', 'UNKNOWN_SPECIES');
    END IF;

    IF cmd->>'outcome' IN ('ACCORD', 'FLAWLESS_ACCORD') THEN
        INSERT INTO collection_service.owned_monster
            (id, player_id, species_id, bond, obtained_source, source_reference)
        VALUES (gen_random_uuid(), player, species, 1, 'REWARD', encounter::text)
        ON CONFLICT DO NOTHING;
        IF FOUND THEN
            decision := 'NEW_SPECIES';
            after_bond := 1;
        ELSE
            -- Do not count a legacy grant with this same event reference as another capture.
            IF EXISTS (SELECT 1 FROM collection_service.owned_monster WHERE player_id = player
                       AND obtained_source = 'REWARD' AND source_reference = encounter::text) THEN
                RETURN jsonb_build_object('error', 'KEY_CONFLICT');
            END IF;
            SELECT bond INTO STRICT before_bond FROM collection_service.owned_monster
                WHERE player_id = player AND species_id = species FOR UPDATE;
            IF before_bond = 5 THEN
                decision := 'MAX_BOND_DUPLICATE';
                after_bond := 5;
            ELSE
                decision := 'DUPLICATE_BOND_INCREASE';
                after_bond := before_bond + 1;
                UPDATE collection_service.owned_monster SET bond = after_bond, entry_version = entry_version + 1
                    WHERE player_id = player AND species_id = species;
            END IF;
        END IF;
    END IF;

    result := cmd || jsonb_build_object(
        'receiptId', receipt_key, 'decision', decision,
        'bondBefore', before_bond, 'bondAfter', after_bond,
        'bonusEntitlement', jsonb_build_object(
            'entitlementId', entitlement_key,
            'kind', CASE WHEN before_bond = 5 THEN 'MAX_BOND_DUPLICATE' ELSE 'NONE' END,
            'standingAmount', CASE WHEN before_bond = 5 THEN '5' ELSE '0' END),
        'collectionVersion', gen_random_uuid(),
        'committedAt', to_char(clock_timestamp() AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"'));
    INSERT INTO collection_service.capture_receipt
        (encounter_id, player_id, result_seq, receipt_id, entitlement_id, command, receipt)
    VALUES (encounter, player, seq, receipt_key, entitlement_key, cmd, result);
    INSERT INTO collection_service.capture_outbox (receipt_id) VALUES (receipt_key);
    RETURN jsonb_build_object('created', true, 'receipt', result);
END;
$$;

REVOKE ALL ON FUNCTION collection_service.settle_capture(JSONB, TEXT, TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION collection_service.settle_capture(JSONB, TEXT, TEXT) TO ${runtime-role};
