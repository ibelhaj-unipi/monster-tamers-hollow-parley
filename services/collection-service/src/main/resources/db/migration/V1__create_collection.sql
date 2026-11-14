CREATE TABLE collection_service.species (
    id UUID PRIMARY KEY,
    name TEXT NOT NULL,
    description TEXT NOT NULL,
    image_reference TEXT NOT NULL,
    force INTEGER NOT NULL,
    cunning INTEGER NOT NULL,
    empathy INTEGER NOT NULL,
    rarity TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT species_name_unique UNIQUE (name),
    CONSTRAINT species_name_nonempty CHECK (length(btrim(name)) > 0),
    CONSTRAINT species_description_nonempty CHECK (length(btrim(description)) > 0),
    CONSTRAINT species_image_reference_nonempty CHECK (length(btrim(image_reference)) > 0),
    CONSTRAINT species_force_range CHECK (force BETWEEN 0 AND 10),
    CONSTRAINT species_cunning_range CHECK (cunning BETWEEN 0 AND 10),
    CONSTRAINT species_empathy_range CHECK (empathy BETWEEN 0 AND 10),
    CONSTRAINT species_rarity_known CHECK (rarity IS NULL OR rarity IN ('COMMON', 'UNCOMMON', 'RARE'))
);

CREATE TABLE collection_service.owned_monster (
    id UUID PRIMARY KEY,
    player_id UUID NOT NULL,
    species_id UUID NOT NULL,
    nickname TEXT,
    bond INTEGER NOT NULL,
    obtained_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    obtained_source TEXT NOT NULL,
    source_reference TEXT,
    CONSTRAINT owned_monster_species_fk FOREIGN KEY (species_id) REFERENCES collection_service.species (id),
    CONSTRAINT owned_monster_bond_nonnegative CHECK (bond >= 0),
    CONSTRAINT owned_monster_obtained_source_known CHECK (obtained_source IN ('STARTER', 'REWARD')),
    CONSTRAINT owned_monster_nickname_nonblank CHECK (
        nickname IS NULL OR (length(btrim(nickname)) > 0 AND length(nickname) <= 80)
    ),
    CONSTRAINT owned_monster_source_reference_nonblank CHECK (
        source_reference IS NULL OR length(btrim(source_reference)) > 0
    )
);

CREATE UNIQUE INDEX owned_monster_player_source_reference_unique
    ON collection_service.owned_monster (player_id, source_reference)
    WHERE source_reference IS NOT NULL;

CREATE INDEX owned_monster_player_id_idx ON collection_service.owned_monster (player_id);
CREATE INDEX owned_monster_species_id_idx ON collection_service.owned_monster (species_id);

CREATE TABLE collection_service.team (
    id UUID PRIMARY KEY,
    player_id UUID NOT NULL,
    name TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT team_one_per_player UNIQUE (player_id),
    CONSTRAINT team_name_nonempty CHECK (length(btrim(name)) > 0 AND length(name) <= 80)
);

CREATE INDEX team_player_id_idx ON collection_service.team (player_id);

CREATE TABLE collection_service.team_member (
    team_id UUID NOT NULL,
    owned_monster_id UUID NOT NULL,
    position INTEGER NOT NULL,
    CONSTRAINT team_member_pk PRIMARY KEY (team_id, owned_monster_id),
    CONSTRAINT team_member_team_fk FOREIGN KEY (team_id) REFERENCES collection_service.team (id),
    CONSTRAINT team_member_owned_monster_fk FOREIGN KEY (owned_monster_id) REFERENCES collection_service.owned_monster (id),
    CONSTRAINT team_member_position_unique UNIQUE (team_id, position),
    CONSTRAINT team_member_position_positive CHECK (position >= 1)
);

CREATE INDEX team_member_owned_monster_id_idx ON collection_service.team_member (owned_monster_id);

GRANT USAGE ON SCHEMA collection_service TO ${runtime-role};
GRANT SELECT ON TABLE collection_service.species TO ${runtime-role};
GRANT SELECT, INSERT, UPDATE ON TABLE collection_service.owned_monster TO ${runtime-role};
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE collection_service.team TO ${runtime-role};
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE collection_service.team_member TO ${runtime-role};
