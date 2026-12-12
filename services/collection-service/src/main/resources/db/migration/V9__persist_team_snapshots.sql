-- A saved team can be edited or deleted without invalidating a committed admission.
CREATE TABLE collection_service.team_snapshot (
    encounter_id UUID PRIMARY KEY,
    snapshot_id UUID NOT NULL UNIQUE,
    snapshot JSONB NOT NULL,
    CHECK (snapshot->>'encounterId' = encounter_id::text AND snapshot->>'snapshotId' = snapshot_id::text)
);
REVOKE ALL ON collection_service.team_snapshot FROM ${runtime-role};
GRANT SELECT, INSERT ON collection_service.team_snapshot TO ${runtime-role};
