-- Membership changes replace rows. Ownership and creation metadata never change.
REVOKE UPDATE ON collection_service.team_member, collection_service.team FROM ${runtime-role};
GRANT UPDATE (name, updated_at, team_version, valid, validation_codes)
    ON collection_service.team TO ${runtime-role};
