package it.unipi.monstertamers.encounterservice.delegation;

import java.util.UUID;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import it.unipi.monstertamers.encounterservice.EncounterProperties;
import it.unipi.monstertamers.encounterservice.client.*;
import it.unipi.monstertamers.encounterservice.delegation.DelegatedCredentials.Operation;

/** Imported only by the experimental launcher, never by the production application. */
@TestConfiguration
public class DelegatedPorts {

	@Bean
	@Primary
	PlayerSnapshotPort delegatedPlayerSnapshot(EncounterProperties properties, DelegatedCredentials credentials) {
		return request -> new HttpPlayerSnapshotClient(properties, credentials.forCall(request.encounterId(),
				request.playerId(), Operation.PLAYER_SNAPSHOT, browserProof())).snapshot(request);
	}

	@Bean
	@Primary
	TeamSnapshotPort delegatedTeamSnapshot(EncounterProperties properties, DelegatedCredentials credentials) {
		return request -> new HttpTeamSnapshotClient(properties, credentials.forCall(request.encounterId(),
				request.playerId(), Operation.TEAM_SNAPSHOT, browserProof())).snapshot(request);
	}

	@Bean
	@Primary
	CapturePort delegatedCapture(EncounterProperties properties, DelegatedCredentials credentials) {
		return new CapturePort() {
			@Override public CollectionReceipt put(CaptureCommand command) {
				return new HttpCaptureClient(properties, credentials.forCall(command.encounterId(), command.playerId(),
						Operation.CAPTURE_WRITE, null)).put(command);
			}
			@Override public CollectionReceipt get(UUID encounterId, UUID playerId) {
				return new HttpCaptureClient(properties, credentials.forCall(encounterId, playerId,
						Operation.CAPTURE_READ, null)).get(encounterId, playerId);
			}
		};
	}

	@Bean
	@Primary
	StandingPort delegatedStanding(EncounterProperties properties, DelegatedCredentials credentials) {
		return new StandingPort() {
			@Override public StandingReceipt put(StandingCommand command) {
				return new HttpStandingClient(properties, credentials.forCall(command.encounterId(), command.playerId(),
						Operation.STANDING_WRITE, null)).put(command);
			}
			@Override public StandingReceipt get(UUID encounterId, UUID playerId) {
				return new HttpStandingClient(properties, credentials.forCall(encounterId, playerId,
						Operation.STANDING_READ, null)).get(encounterId, playerId);
			}
		};
	}

	private static String browserProof() {
		var authentication = SecurityContextHolder.getContext().getAuthentication();
		return authentication instanceof JwtAuthenticationToken jwt && jwt.isAuthenticated()
				? jwt.getToken().getTokenValue() : null;
	}
}
