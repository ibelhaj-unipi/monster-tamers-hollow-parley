CREATE TABLE player_service.players (
    player_id UUID PRIMARY KEY,
    oidc_issuer TEXT NOT NULL,
    oidc_subject TEXT NOT NULL,
    display_name TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT players_oidc_issuer_nonempty CHECK (length(btrim(oidc_issuer)) > 0),
    CONSTRAINT players_oidc_subject_nonempty CHECK (length(btrim(oidc_subject)) > 0),
    CONSTRAINT players_oidc_identity_unique UNIQUE (oidc_issuer, oidc_subject)
);

GRANT USAGE ON SCHEMA player_service TO ${runtime-role};
GRANT SELECT, INSERT ON TABLE player_service.players TO ${runtime-role};