package it.unipi.monstertamers.encounterservice.persistence;

import java.time.Instant;
import java.util.UUID;

public record Operation(UUID operationId, UUID playerId, String idempotencyKey, String requestDigest, UUID sightingId,
		UUID encounterId, String status, String rejectionCode, Instant createdAt) {

	public static final String ADMISSION_PENDING = "ADMISSION_PENDING";
	public static final String ADMISSION_REJECTED = "ADMISSION_REJECTED";
	public static final String RESOLVING = "RESOLVING";
	public static final String RESULT_RECORDED = "RESULT_RECORDED";

}
