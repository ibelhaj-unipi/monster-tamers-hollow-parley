package it.unipi.monstertamers.encounterservice;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import it.unipi.monstertamers.encounterservice.api.ApiException;
import it.unipi.monstertamers.encounterservice.service.EncounterService;
import it.unipi.monstertamers.encounterservice.service.HistoryService;
import it.unipi.monstertamers.encounterservice.service.IdentityService;
import it.unipi.monstertamers.encounterservice.service.OperationView;
import it.unipi.monstertamers.encounterservice.service.PlayerContext;
import it.unipi.monstertamers.encounterservice.service.SightingService;

/** Wiring/security tests: services are mocked, so no database or upstream service is needed. */
@SpringBootTest(properties = {
		"ENCOUNTER_OIDC_ISSUER=https://identity.example.test/encounter-test",
		"ENCOUNTER_OIDC_JWK_SET_URI=https://identity.example.test/jwks",
		"ENCOUNTER_OIDC_AUDIENCE=encounter-service-test",
		"ENCOUNTER_DB_RUNTIME_USER=unused",
		"ENCOUNTER_DB_RUNTIME_PASSWORD=unused",
		"encounter.settlement.worker-enabled=false" })
@AutoConfigureMockMvc
class EncounterControllerTests {

	private static final UUID PLAYER_ID = UUID.fromString("00000000-0000-4000-8000-0000000000aa");
	private static final UUID OPERATION_ID = UUID.fromString("00000000-0000-4000-8000-0000000000bb");
	private static final UUID ENCOUNTER_ID = UUID.fromString("00000000-0000-4000-8000-0000000000cc");

	@Autowired
	MockMvc mvc;
	@MockitoBean
	IdentityService identity;
	@MockitoBean
	SightingService sightings;
	@MockitoBean
	EncounterService encounters;
	@MockitoBean
	HistoryService history;

	private static RequestPostProcessor user() {
		return jwt().jwt(token -> token.issuer("https://identity.example.test/encounter-test").subject("subject-1"));
	}

	private void identified() {
		when(identity.resolve(eq("https://identity.example.test/encounter-test"), eq("subject-1"), any()))
			.thenReturn(new PlayerContext(PLAYER_ID, "https://identity.example.test/encounter-test", "subject-1", 1, "0"));
	}

	// --- authentication: every /api/** route requires a bearer token ------------------------------------------

	@Test
	void everyPublicRouteRejectsMissingAuthenticationWith401() throws Exception {
		mvc.perform(get("/api/v1/sightings/me")).andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHENTICATED")).andExpect(jsonPath("$.retryable").value(false))
			.andExpect(jsonPath("$.correlationId").isNotEmpty());
		mvc.perform(post("/api/v1/sightings/me").header("Idempotency-Key", "k").contentType(MediaType.APPLICATION_JSON)
			.content("{\"tier\":1,\"rulesVersion\":\"v1.0\"}")).andExpect(status().isUnauthorized());
		mvc.perform(post("/api/v1/encounters").header("Idempotency-Key", "k").contentType(MediaType.APPLICATION_JSON)
			.content("{}")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/v1/encounter-operations/" + OPERATION_ID)).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/v1/encounters").param("limit", "10")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/v1/encounters/" + ENCOUNTER_ID)).andExpect(status().isUnauthorized());
		verifyNoInteractions(identity, sightings, encounters, history);
	}

	@Test
	void malformedOrForeignBearerTokensAreRejectedWith401() throws Exception {
		mvc.perform(get("/api/v1/sightings/me").header("Authorization", "Bearer not-a-jwt"))
			.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
		mvc.perform(get("/api/v1/sightings/me").header("Authorization", "Basic dXNlcjpwYXNz"))
			.andExpect(status().isUnauthorized());
		verifyNoInteractions(identity, sightings);
	}

	@Test
	void internalRoutesAreDeniedEvenForAuthenticatedCallersAndUnknownRoutesAreNotExposed() throws Exception {
		mvc.perform(put("/internal/v1/encounter-captures/" + ENCOUNTER_ID).with(user()).contentType(MediaType.APPLICATION_JSON)
			.content("{}")).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mvc.perform(get("/internal/v1/anything").with(user())).andExpect(status().isForbidden());
		mvc.perform(get("/internal/v1/anything")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/v1/unknown").with(user())).andExpect(status().isNotFound());
		mvc.perform(get("/elsewhere").with(user())).andExpect(status().isForbidden());
	}

	@Test
	void csrfIsDisabledSoAuthenticatedPostsNeedNoToken() throws Exception {
		identified();
		when(sightings.request(any(), eq("csrf"), eq(1), eq("v1.0")))
			.thenReturn(new SightingService.Created(true, sighting()));
		mvc.perform(post("/api/v1/sightings/me").with(user()).header("Idempotency-Key", "csrf")
			.contentType(MediaType.APPLICATION_JSON).content("{\"tier\":1,\"rulesVersion\":\"v1.0\"}"))
			.andExpect(status().isCreated());
	}

	// --- sightings ---------------------------------------------------------------------------------------------

	private static SightingService.PublicSighting sighting() {
		return new SightingService.PublicSighting(UUID.fromString("00000000-0000-4000-8000-000000000001"), 1,
				UUID.fromString("10000000-0000-4000-8000-000000000004"), 1, "v1.0");
	}

	@Test
	void getSightingReturnsOnlyThePublicFieldsAndNeverTheHiddenJitter() throws Exception {
		identified();
		when(sightings.open(any())).thenReturn(Optional.of(sighting()));
		mvc.perform(get("/api/v1/sightings/me").with(user())).andExpect(status().isOk())
			.andExpect(jsonPath("$.sightingId").value("00000000-0000-4000-8000-000000000001"))
			.andExpect(jsonPath("$.sightingVersion").value(1))
			.andExpect(jsonPath("$.speciesId").value("10000000-0000-4000-8000-000000000004"))
			.andExpect(jsonPath("$.tier").value(1)).andExpect(jsonPath("$.rulesVersion").value("v1.0"))
			.andExpect(jsonPath("$.length()").value(5)).andExpect(jsonPath("$.jitter").doesNotExist())
			.andExpect(jsonPath("$.rarity").doesNotExist());
	}

	@Test
	void getSightingWithoutOpenSightingIsUniform404AndNeverGenerates() throws Exception {
		identified();
		when(sightings.open(any())).thenReturn(Optional.empty());
		mvc.perform(get("/api/v1/sightings/me").with(user())).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
		verify(sightings).open(any());
	}

	@Test
	void postSightingReturns201ForNewAnd200ForExistingWithLocation() throws Exception {
		identified();
		when(sightings.request(any(), eq("new"), eq(2), eq("v1.0")))
			.thenReturn(new SightingService.Created(true, sighting()));
		when(sightings.request(any(), eq("existing"), eq(2), eq("v1.0")))
			.thenReturn(new SightingService.Created(false, sighting()));
		mvc.perform(post("/api/v1/sightings/me").with(user()).header("Idempotency-Key", "new")
			.contentType(MediaType.APPLICATION_JSON).content("{\"tier\":2,\"rulesVersion\":\"v1.0\"}"))
			.andExpect(status().isCreated()).andExpect(header().string("Location", "/api/v1/sightings/me"))
			.andExpect(jsonPath("$.tier").value(1));
		mvc.perform(post("/api/v1/sightings/me").with(user()).header("Idempotency-Key", "existing")
			.contentType(MediaType.APPLICATION_JSON).content("{\"tier\":2,\"rulesVersion\":\"v1.0\"}"))
			.andExpect(status().isOk());
	}

	@Test
	void postSightingValidatesKeyBodyFieldsAndTypes() throws Exception {
		identified();
		String ok = "{\"tier\":1,\"rulesVersion\":\"v1.0\"}";
		mvc.perform(post("/api/v1/sightings/me").with(user()).contentType(MediaType.APPLICATION_JSON).content(ok))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		for (String body : new String[] { "{}", "{\"tier\":1}", "{\"tier\":\"1\",\"rulesVersion\":\"v1.0\"}",
				"{\"tier\":1.5,\"rulesVersion\":\"v1.0\"}", "{\"tier\":1,\"rulesVersion\":\"v1.0\",\"jitter\":0}",
				"{\"tier\":1,\"rulesVersion\":7}", "[]", "not json" }) {
			mvc.perform(post("/api/v1/sightings/me").with(user()).header("Idempotency-Key", "k")
				.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}
	}

	@Test
	void domainErrorsUseTheCommonErrorEnvelope() throws Exception {
		identified();
		when(sightings.request(any(), any(), eq(3), any())).thenThrow(new ApiException(422, "NOT_READY", false));
		mvc.perform(post("/api/v1/sightings/me").with(user()).header("Idempotency-Key", "k")
			.contentType(MediaType.APPLICATION_JSON).content("{\"tier\":3,\"rulesVersion\":\"v1.0\"}"))
			.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("NOT_READY"))
			.andExpect(jsonPath("$.retryable").value(false)).andExpect(jsonPath("$.message").isNotEmpty());
		when(identity.resolve(any(), any(), any())).thenThrow(new ApiException(503, "DEPENDENCY_UNAVAILABLE", true));
		mvc.perform(get("/api/v1/sightings/me").with(user())).andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.retryable").value(true));
	}

	// --- encounters --------------------------------------------------------------------------------------------

	private static final String ADMIT_BODY = "{\"sightingId\":\"00000000-0000-4000-8000-000000000001\","
			+ "\"teamId\":\"00000000-0000-4000-8000-000000000002\","
			+ "\"expectedSightingVersion\":1,\"expectedTeamVersion\":\"team-v1\",\"rulesVersion\":\"v1.0\"}";

	@Test
	void postEncounterReturns202WithOperationLocation() throws Exception {
		identified();
		when(encounters.admit(any(), eq("admit"), any()))
			.thenReturn(new OperationView(OPERATION_ID, "RESULT_RECORDED", ENCOUNTER_ID, null));
		mvc.perform(post("/api/v1/encounters").with(user()).header("Idempotency-Key", "admit")
			.contentType(MediaType.APPLICATION_JSON).content(ADMIT_BODY)).andExpect(status().isAccepted())
			.andExpect(header().string("Location", "/api/v1/encounter-operations/" + OPERATION_ID))
			.andExpect(jsonPath("$.operationId").value(OPERATION_ID.toString()))
			.andExpect(jsonPath("$.status").value("RESULT_RECORDED"))
			.andExpect(jsonPath("$.encounterId").value(ENCOUNTER_ID.toString()))
			.andExpect(jsonPath("$.rejectionCode").doesNotExist());
		verify(encounters).admit(any(), eq("admit"), eq(new EncounterService.AdmitRequest(
				UUID.fromString("00000000-0000-4000-8000-000000000001"), 1,
				UUID.fromString("00000000-0000-4000-8000-000000000002"), "team-v1", "v1.0")));
	}

	@Test
	void postEncounterRejectsClientSuppliedStatsResultsRewardsAndMissingKey() throws Exception {
		identified();
		mvc.perform(post("/api/v1/encounters").with(user()).contentType(MediaType.APPLICATION_JSON).content(ADMIT_BODY))
			.andExpect(status().isBadRequest());
		for (String extra : new String[] { "\"outcome\":\"ACCORD\"", "\"standing\":\"999\"", "\"teamPower\":99",
				"\"playerId\":\"00000000-0000-4000-8000-0000000000aa\"" }) {
			String body = ADMIT_BODY.substring(0, ADMIT_BODY.length() - 1) + "," + extra + "}";
			mvc.perform(post("/api/v1/encounters").with(user()).header("Idempotency-Key", "k")
				.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		}
		mvc.perform(post("/api/v1/encounters").with(user()).header("Idempotency-Key", "k")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"sightingId\":\"nope\",\"expectedSightingVersion\":1,\"expectedTeamVersion\":\"t\",\"rulesVersion\":\"v1.0\"}"))
			.andExpect(status().isBadRequest());
		verifyNoInteractions(encounters);
	}

	@Test
	void rejectedAdmissionIsStillA202OperationWithRejectionCode() throws Exception {
		identified();
		when(encounters.admit(any(), any(), any()))
			.thenReturn(new OperationView(OPERATION_ID, "ADMISSION_REJECTED", ENCOUNTER_ID, "DEPENDENCY_UNAVAILABLE"));
		mvc.perform(post("/api/v1/encounters").with(user()).header("Idempotency-Key", "k")
			.contentType(MediaType.APPLICATION_JSON).content(ADMIT_BODY)).andExpect(status().isAccepted())
			.andExpect(jsonPath("$.status").value("ADMISSION_REJECTED"))
			.andExpect(jsonPath("$.rejectionCode").value("DEPENDENCY_UNAVAILABLE"));
	}

	@Test
	void operationAndHistoryRoutesDelegateToServices() throws Exception {
		identified();
		when(encounters.operation(any(), eq(OPERATION_ID)))
			.thenReturn(new OperationView(OPERATION_ID, "RECONCILED", ENCOUNTER_ID, null));
		mvc.perform(get("/api/v1/encounter-operations/" + OPERATION_ID).with(user())).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("RECONCILED"));
		mvc.perform(get("/api/v1/encounter-operations/not-a-uuid").with(user())).andExpect(status().isBadRequest());

		var page = Json.object();
		page.putArray("items").addObject().put("encounterId", ENCOUNTER_ID.toString()).put("outcome", "ACCORD");
		page.putNull("nextCursor");
		when(history.list(any(), eq(5), eq((String) null))).thenReturn(page);
		mvc.perform(get("/api/v1/encounters").param("limit", "5").with(user())).andExpect(status().isOk())
			.andExpect(jsonPath("$.items[0].outcome").value("ACCORD")).andExpect(jsonPath("$.nextCursor").isEmpty());
		mvc.perform(get("/api/v1/encounters").with(user())).andExpect(status().isBadRequest());
		mvc.perform(get("/api/v1/encounters").param("limit", "abc").with(user())).andExpect(status().isBadRequest());

		var detail = Json.object();
		detail.put("encounterId", ENCOUNTER_ID.toString());
		detail.put("effectsStatus", "PENDING");
		when(history.detail(any(), eq(ENCOUNTER_ID))).thenReturn(detail);
		mvc.perform(get("/api/v1/encounters/" + ENCOUNTER_ID).with(user())).andExpect(status().isOk())
			.andExpect(jsonPath("$.effectsStatus").value("PENDING"));
		when(history.detail(any(), eq(UUID.fromString("00000000-0000-4000-8000-0000000000dd"))))
			.thenThrow(ApiException.notFound());
		mvc.perform(get("/api/v1/encounters/00000000-0000-4000-8000-0000000000dd").with(user()))
			.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
	}

}
