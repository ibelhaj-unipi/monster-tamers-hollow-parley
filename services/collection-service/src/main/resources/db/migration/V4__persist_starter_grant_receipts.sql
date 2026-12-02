CREATE TABLE collection_service.starter_grant_receipt (
    receipt_id UUID PRIMARY KEY,
    player_id UUID NOT NULL UNIQUE,
    grant_id UUID NOT NULL UNIQUE,
    rules_version TEXT NOT NULL,
    starter_policy_digest CHAR(64) NOT NULL,
    starter_species_one TEXT NOT NULL,
    starter_species_two TEXT NOT NULL,
    starter_species_three TEXT NOT NULL,
    collection_version UUID NOT NULL,
    committed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT starter_receipt_rules_version_nonblank CHECK (length(btrim(rules_version)) > 0),
    CONSTRAINT starter_receipt_policy_digest_hex CHECK (starter_policy_digest ~ '^[0-9a-f]{64}$'),
    CONSTRAINT starter_receipt_starters_fixed CHECK (
        starter_species_one = 'Mossgrum'
        AND starter_species_two = 'Quillwick'
        AND starter_species_three = 'Glimmoth'
    )
);

REVOKE ALL ON TABLE collection_service.starter_grant_receipt FROM ${runtime-role};
GRANT SELECT, INSERT ON TABLE collection_service.starter_grant_receipt TO ${runtime-role};
