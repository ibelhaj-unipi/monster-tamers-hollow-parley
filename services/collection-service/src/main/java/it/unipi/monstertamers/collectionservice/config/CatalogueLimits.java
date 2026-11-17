package it.unipi.monstertamers.collectionservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

@ConfigurationProperties(prefix = "collection.catalogue")
@Validated
public record CatalogueLimits(@Min(1) @Max(500) int maxLimit) { }
