CREATE TABLE player_service.player_state (
    player_id UUID PRIMARY KEY REFERENCES player_service.players(player_id),
    standing NUMERIC NOT NULL DEFAULT 0 CHECK (standing >= 0 AND standing = trunc(standing) AND standing <> 'NaN'::numeric AND standing <> 'Infinity'::numeric),
    charter TEXT CHECK (charter IN ('DROVER', 'WAYFINDER', 'MEDIATOR')),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
INSERT INTO player_service.player_state (player_id) SELECT player_id FROM player_service.players;
GRANT SELECT, INSERT (player_id) ON player_service.player_state TO ${runtime-role};
GRANT UPDATE (charter, updated_at) ON player_service.player_state TO ${runtime-role};
