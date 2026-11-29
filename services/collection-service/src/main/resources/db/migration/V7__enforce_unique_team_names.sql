CREATE UNIQUE INDEX team_player_name_unique
    ON collection_service.team (player_id, lower(name));
