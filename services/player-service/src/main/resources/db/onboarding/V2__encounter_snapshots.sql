CREATE TABLE player_service.encounter_snapshots (
    snapshot_id UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    encounter_id UUID PRIMARY KEY,
    player_id UUID NOT NULL REFERENCES player_service.players(player_id),
    tier INTEGER NOT NULL CHECK (tier BETWEEN 1 AND 3),
    charter TEXT NOT NULL CHECK (charter IN ('DROVER', 'WAYFINDER', 'MEDIATOR')),
    standing NUMERIC NOT NULL,
    progression_version UUID NOT NULL,
    applied_result_seq NUMERIC NOT NULL,
    rules_version TEXT NOT NULL,
    request_key TEXT NOT NULL CHECK (request_key ~ '^[A-Za-z0-9._:-]{1,128}$'),
    UNIQUE (player_id, request_key)
);
GRANT SELECT, INSERT ON player_service.encounter_snapshots TO ${runtime-role};
