package it.unipi.monstertamers.collectionservice;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import it.unipi.monstertamers.collectionservice.api.ApiErrorWriter;
import it.unipi.monstertamers.collectionservice.api.ApiExceptionHandler;
import it.unipi.monstertamers.collectionservice.collection.TeamService;
import it.unipi.monstertamers.collectionservice.collection.TeamSnapshotController;
import it.unipi.monstertamers.collectionservice.collection.AdmissionSnapshotService;
import it.unipi.monstertamers.collectionservice.security.SecurityConfiguration;

@WebMvcTest(value = TeamSnapshotController.class, properties = {
		"spring.security.oauth2.resourceserver.jwt.issuer-uri=https://identity.example.test/realm",
		"spring.security.oauth2.resourceserver.jwt.jwk-set-uri=https://identity.example.test/jwks",
		"spring.security.oauth2.resourceserver.jwt.audiences=collection-test",
		"collection.security.internal-audience=service-internal",
		"collection.security.team-snapshot-caller-azp=encounter-service",
		"collection.security.team-snapshot-caller-sub=service-account-encounter"})
@ImportAutoConfiguration(ServletWebSecurityAutoConfiguration.class)
@Import({SecurityConfiguration.class, ApiExceptionHandler.class, ApiErrorWriter.class})
class TeamSnapshotControllerTests {
	private static final UUID PLAYER_ID = UUID.fromString("30000000-0000-4000-8000-000000000001");
	private static final UUID TEAM_ID = UUID.fromString("70000000-0000-4000-8000-000000000001");
	private static final UUID ENCOUNTER_ID = UUID.fromString("80000000-0000-4000-8000-000000000001");
	private static final AdmissionSnapshotService.Snapshot SNAPSHOT = new AdmissionSnapshotService.Snapshot(
			UUID.randomUUID(), ENCOUNTER_ID, TEAM_ID, PLAYER_ID, "3", "v1.0", "v1.0", "0", List.of());

	@Autowired MockMvc mockMvc;
	@MockitoBean TeamService teams;
	@MockitoBean AdmissionSnapshotService admissions;

	@Test
	void configuredEncounterServiceCanRequestATeamSnapshotOverHttps() throws Exception {
		when(admissions.admit(PLAYER_ID, TEAM_ID, ENCOUNTER_ID, 3, "v1.0")).thenReturn(new AdmissionSnapshotService.Result(true, SNAPSHOT));
		mockMvc.perform(post("/internal/v1/team-snapshots").secure(true).with(encounterService())
					.contentType(MediaType.APPLICATION_JSON).content(snapshotRequest()))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.encounterId").value(ENCOUNTER_ID.toString()))
				.andExpect(jsonPath("$.teamId").value(TEAM_ID.toString()))
				.andExpect(jsonPath("$.playerId").value(PLAYER_ID.toString()));
	}

	@Test
	void reportsInvalidatedMembershipAsConflict() throws Exception {
		when(admissions.admit(PLAYER_ID, TEAM_ID, ENCOUNTER_ID, 3, "v1.0"))
				.thenThrow(new ResponseStatusException(HttpStatus.CONFLICT));
		mockMvc.perform(post("/internal/v1/team-snapshots").secure(true).with(encounterService())
					.contentType(MediaType.APPLICATION_JSON).content(snapshotRequest()))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("KEY_CONFLICT"));
	}

	@Test
	void rejectsNonEncounterCallersAndUnauthenticatedRequests() throws Exception {
		mockMvc.perform(post("/internal/v1/team-snapshots").secure(true).with(jwt()
					.jwt(token -> token.subject("service-account-encounter").claim("azp", "encounter-service")
							.audience(List.of("collection-test", "service-internal")))
					.authorities(new SimpleGrantedAuthority("SCOPE_collection:starter-grant:write")))
					.contentType(MediaType.APPLICATION_JSON).content(snapshotRequest()))
				.andExpect(status().isForbidden());
		mockMvc.perform(post("/internal/v1/team-snapshots").contentType(MediaType.APPLICATION_JSON)
					.content(snapshotRequest()))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void rejectsMalformedSnapshotRequests() throws Exception {
		mockMvc.perform(post("/internal/v1/team-snapshots").secure(true).with(encounterService())
					.contentType(MediaType.APPLICATION_JSON).content(snapshotRequest().replace("\"teamId\":", "\"unexpected\":0,\"teamId\":")))
				.andExpect(status().isBadRequest());
	}

	private static org.springframework.test.web.servlet.request.RequestPostProcessor encounterService() {
		return jwt().jwt(token -> token.claim("player_id", PLAYER_ID.toString()).subject("service-account-encounter").claim("azp", "encounter-service")
				.audience(List.of("collection-test", "service-internal")))
				.authorities(new SimpleGrantedAuthority("SCOPE_collection:team-snapshot:read"));
	}

	private static String snapshotRequest() {
		return "{\"encounterId\":\"" + ENCOUNTER_ID + "\",\"playerId\":\"" + PLAYER_ID
				+ "\",\"teamId\":\"" + TEAM_ID + "\",\"expectedTeamVersion\":3,\"rulesVersion\":\"v1.0\"}";
	}
}
