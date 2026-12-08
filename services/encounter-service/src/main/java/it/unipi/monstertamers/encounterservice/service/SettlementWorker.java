package it.unipi.monstertamers.encounterservice.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import it.unipi.monstertamers.encounterservice.EncounterProperties;

/** Background retry loop for settlement intents and stale admissions. */
@Component
@ConditionalOnProperty(name = "encounter.settlement.worker-enabled", havingValue = "true", matchIfMissing = false)
public class SettlementWorker {

	private static final Logger LOGGER = LoggerFactory.getLogger(SettlementWorker.class);

	private final SettlementService settlement;
	private final EncounterService encounters;
	private final EncounterProperties properties;

	public SettlementWorker(SettlementService settlement, EncounterService encounters,
			EncounterProperties properties) {
		this.settlement = settlement;
		this.encounters = encounters;
		this.properties = properties;
	}

	@Scheduled(fixedDelayString = "${encounter.settlement.interval-millis:5000}")
	void run() {
		try {
			encounters.expireStaleAdmissions();
			settlement.processDue(properties.settlement().batchSize());
		}
		catch (RuntimeException error) {
			LOGGER.warn("Settlement cycle failed: {}", error.getClass().getSimpleName());
		}
	}

}
