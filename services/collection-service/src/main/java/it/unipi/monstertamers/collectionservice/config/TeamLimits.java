package it.unipi.monstertamers.collectionservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "collection.team")
public record TeamLimits(int maxSize) {
}
