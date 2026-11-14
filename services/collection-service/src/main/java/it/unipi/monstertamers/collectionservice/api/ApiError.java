package it.unipi.monstertamers.collectionservice.api;

public record ApiError(String code, String message, boolean retryable, String correlationId) { }
