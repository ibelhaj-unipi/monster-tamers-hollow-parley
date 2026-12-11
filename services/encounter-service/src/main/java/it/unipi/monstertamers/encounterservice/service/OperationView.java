package it.unipi.monstertamers.encounterservice.service;

import java.util.UUID;

/** Public operation resource {operationId,status,encounterId,rejectionCode}. */
public record OperationView(UUID operationId, String status, UUID encounterId, String rejectionCode) {
}
