ALTER TABLE collection_service.species
    ADD COLUMN species_version TEXT NOT NULL DEFAULT 'v1.0',
    ADD COLUMN habitat TEXT,
    ADD COLUMN trait TEXT;

UPDATE collection_service.species
SET habitat = CASE name
        WHEN 'Mossgrum' THEN 'MARSH' WHEN 'Quillwick' THEN 'CANOPY'
        WHEN 'Glimmoth' THEN 'CAVERN' WHEN 'Dunekit' THEN 'DUNES'
        WHEN 'Cragmaw' THEN 'CLIFF' WHEN 'Thrumlark' THEN 'CLIFF'
        WHEN 'Bogwhisper' THEN 'MARSH' WHEN 'Veilfang' THEN 'CANOPY'
        WHEN 'Hollowstag' THEN 'CAVERN' WHEN 'Saltwyrm' THEN 'DUNES'
        ELSE 'UNKNOWN' END,
    trait = CASE name
        WHEN 'Mossgrum' THEN 'STEADFAST' WHEN 'Quillwick' THEN 'MIRROR'
        WHEN 'Glimmoth' THEN 'SWAY_FORCE' WHEN 'Dunekit' THEN 'PACK'
        WHEN 'Cragmaw' THEN 'KEYSTONE' WHEN 'Thrumlark' THEN 'SWAY_EMPATHY'
        WHEN 'Bogwhisper' THEN 'PACK' WHEN 'Veilfang' THEN 'SWAY_CUNNING'
        WHEN 'Hollowstag' THEN 'KEYSTONE' WHEN 'Saltwyrm' THEN 'STEADFAST'
        ELSE 'NONE' END;

ALTER TABLE collection_service.species
    ALTER COLUMN habitat SET NOT NULL,
    ALTER COLUMN trait SET NOT NULL,
    ALTER COLUMN rarity SET NOT NULL,
    ADD CONSTRAINT species_habitat_known CHECK (habitat IN ('MARSH', 'CANOPY', 'CAVERN', 'DUNES', 'CLIFF')),
    ADD CONSTRAINT species_trait_known CHECK (trait IN (
        'STEADFAST', 'MIRROR', 'SWAY_FORCE', 'SWAY_CUNNING', 'SWAY_EMPATHY', 'PACK', 'KEYSTONE'
    ));

-- Remove corrupt cross-player links before applying the ownership constraints.
DELETE FROM collection_service.team_member tm
USING collection_service.team t, collection_service.owned_monster om
WHERE tm.team_id = t.id AND tm.owned_monster_id = om.id AND t.player_id <> om.player_id;

-- If duplicate instances occupied one team, keep the earliest position for the species.
-- Recompute the canonical instance in each statement instead of requiring TEMP privilege.
WITH owner_rows AS (
    SELECT id AS old_id,
           first_value(id) OVER (PARTITION BY player_id, species_id ORDER BY obtained_at, id) AS canonical_id
    FROM collection_service.owned_monster
), ranked AS (
    SELECT tm.ctid AS row_id,
           row_number() OVER (PARTITION BY tm.team_id, m.canonical_id ORDER BY tm.position, tm.ctid) AS species_rank
    FROM collection_service.team_member tm
    JOIN owner_rows m ON m.old_id = tm.owned_monster_id
)
DELETE FROM collection_service.team_member tm
USING ranked r
WHERE tm.ctid = r.row_id AND r.species_rank > 1;

WITH owner_rows AS (
    SELECT id AS old_id,
           first_value(id) OVER (PARTITION BY player_id, species_id ORDER BY obtained_at, id) AS canonical_id
    FROM collection_service.owned_monster
)
UPDATE collection_service.team_member tm
SET owned_monster_id = m.canonical_id
FROM owner_rows m
WHERE tm.owned_monster_id = m.old_id AND m.old_id <> m.canonical_id;

DELETE FROM collection_service.team_member WHERE position > 3;

UPDATE collection_service.team_member SET position = position + 3;
WITH ordered AS (
    SELECT ctid AS row_id,
           row_number() OVER (PARTITION BY team_id ORDER BY position)::INTEGER AS new_position
    FROM collection_service.team_member
)
UPDATE collection_service.team_member tm SET position = ordered.new_position
FROM ordered WHERE tm.ctid = ordered.row_id;

WITH owner_rows AS (
    SELECT id,
           first_value(id) OVER (PARTITION BY player_id, species_id ORDER BY obtained_at, id) AS canonical_id,
           max(bond) OVER (PARTITION BY player_id, species_id) AS max_bond
    FROM collection_service.owned_monster
)
UPDATE collection_service.owned_monster om
SET bond = GREATEST(1, LEAST(5, m.max_bond))
FROM owner_rows m
WHERE om.id = m.canonical_id;

WITH ranked AS (
    SELECT id, row_number() OVER (PARTITION BY player_id, species_id ORDER BY obtained_at, id) AS owner_rank
    FROM collection_service.owned_monster
)
DELETE FROM collection_service.owned_monster om
USING ranked r
WHERE om.id = r.id AND r.owner_rank > 1;

DROP INDEX collection_service.owned_monster_player_source_reference_unique;
ALTER TABLE collection_service.owned_monster
    ADD COLUMN entry_version BIGINT NOT NULL DEFAULT 0,
    ADD CONSTRAINT owned_monster_bond_range CHECK (bond BETWEEN 1 AND 5),
    ADD CONSTRAINT owned_monster_player_species_unique UNIQUE (player_id, species_id),
    ADD CONSTRAINT owned_monster_id_player_unique UNIQUE (id, player_id),
    ADD CONSTRAINT owned_monster_entry_version_nonnegative CHECK (entry_version >= 0);

ALTER TABLE collection_service.team
    ADD CONSTRAINT team_id_player_unique UNIQUE (id, player_id),
    ADD COLUMN team_version BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN rules_version TEXT NOT NULL DEFAULT 'v1.0',
    ADD COLUMN valid BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN validation_codes TEXT[] NOT NULL DEFAULT ARRAY['TEAM_EMPTY']::TEXT[];

ALTER TABLE collection_service.team_member ADD COLUMN player_id UUID;
UPDATE collection_service.team_member tm SET player_id = t.player_id
FROM collection_service.team t WHERE t.id = tm.team_id;
ALTER TABLE collection_service.team_member
    ALTER COLUMN player_id SET NOT NULL,
    DROP CONSTRAINT team_member_team_fk,
    DROP CONSTRAINT team_member_owned_monster_fk,
    ADD CONSTRAINT team_member_team_owner_fk FOREIGN KEY (team_id, player_id)
        REFERENCES collection_service.team (id, player_id),
    ADD CONSTRAINT team_member_owned_owner_fk FOREIGN KEY (owned_monster_id, player_id)
        REFERENCES collection_service.owned_monster (id, player_id),
    DROP CONSTRAINT team_member_position_positive,
    ADD CONSTRAINT team_member_position_range CHECK (position BETWEEN 1 AND 3);

CREATE INDEX team_member_team_owner_idx ON collection_service.team_member (team_id, player_id);
CREATE INDEX team_member_monster_owner_idx ON collection_service.team_member (owned_monster_id, player_id);

UPDATE collection_service.team t
SET valid = member_count.count BETWEEN 1 AND 3,
    validation_codes = CASE WHEN member_count.count = 0 THEN ARRAY['TEAM_EMPTY']::TEXT[] ELSE ARRAY[]::TEXT[] END
FROM (
    SELECT t2.id, count(tm.team_id)::INTEGER AS count
    FROM collection_service.team t2
    LEFT JOIN collection_service.team_member tm ON tm.team_id = t2.id
    GROUP BY t2.id
) AS member_count
WHERE t.id = member_count.id;

GRANT SELECT, INSERT, UPDATE ON TABLE collection_service.team TO ${runtime-role};
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE collection_service.team_member TO ${runtime-role};
REVOKE UPDATE ON TABLE collection_service.owned_monster FROM ${runtime-role};
