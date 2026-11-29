package it.unipi.monstertamers.collectionservice.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties(prefix = "collection.team")
@Validated
public record TeamLimits(@Min(1) int maxTeams, @Min(1) int maxMembers,
		@Min(1) @Max(80) int maxNameLength, @NotBlank String namePattern) { }
