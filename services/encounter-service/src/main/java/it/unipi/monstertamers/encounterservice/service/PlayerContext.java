package it.unipi.monstertamers.encounterservice.service;

import java.util.UUID;

/** The authenticated caller mapped to Player's canonical id and committed Rank. */
public record PlayerContext(UUID playerId, String issuer, String subject, int rank, String standing) {
}
