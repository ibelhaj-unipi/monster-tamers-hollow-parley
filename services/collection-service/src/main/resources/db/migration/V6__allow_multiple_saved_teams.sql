ALTER TABLE collection_service.team
    DROP CONSTRAINT team_one_per_player;

ALTER TABLE collection_service.team_member
    DROP CONSTRAINT team_member_position_range,
    ADD CONSTRAINT team_member_position_positive CHECK (position >= 1);
