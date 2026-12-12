-- A starter grant intentionally shares its source reference across three rows.
CREATE UNIQUE INDEX owned_monster_player_reward_reference_unique
    ON collection_service.owned_monster (player_id, source_reference)
    WHERE obtained_source = 'REWARD';
