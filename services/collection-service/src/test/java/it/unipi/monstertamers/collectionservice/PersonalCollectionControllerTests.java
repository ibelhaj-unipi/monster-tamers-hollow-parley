package it.unipi.monstertamers.collectionservice;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import it.unipi.monstertamers.collectionservice.api.ApiErrorWriter;
import it.unipi.monstertamers.collectionservice.api.ApiExceptionHandler;
import it.unipi.monstertamers.collectionservice.collection.PersonalCollectionController;
import it.unipi.monstertamers.collectionservice.collection.PersonalCollectionDtos;
import it.unipi.monstertamers.collectionservice.collection.PersonalCollectionService;
import it.unipi.monstertamers.collectionservice.collection.SpeciesDtos;
import it.unipi.monstertamers.collectionservice.security.PlayerIdentityResolver;
import it.unipi.monstertamers.collectionservice.security.SecurityConfiguration;

@WebMvcTest(value = PersonalCollectionController.class, properties = {
		"collection.security.internal-audience=service-internal",
		"spring.security.oauth2.resourceserver.jwt.issuer-uri=https://identity.example.test/realm",
		"spring.security.oauth2.resourceserver.jwt.jwk-set-uri=https://identity.example.test/jwks",
		"spring.security.oauth2.resourceserver.jwt.audiences=collection-test"})
@ImportAutoConfiguration(ServletWebSecurityAutoConfiguration.class)
@Import({SecurityConfiguration.class, ApiExceptionHandler.class, ApiErrorWriter.class})
class PersonalCollectionControllerTests {
	private static final UUID PLAYER_ONE = UUID.fromString("30000000-0000-4000-8000-000000000001");
	private static final UUID PLAYER_TWO = UUID.fromString("30000000-0000-4000-8000-000000000002");
	private static final UUID MONSTER_ID = UUID.fromString("40000000-0000-4000-8000-000000000001");
	private static final PersonalCollectionDtos.MonsterView MONSTER = new PersonalCollectionDtos.MonsterView(
			MONSTER_ID, null, 1, OffsetDateTime.parse("2026-01-01T00:00:00Z"),
			new SpeciesDtos.SpeciesView(UUID.fromString("10000000-0000-4000-8000-000000000001"), "v1.0", "Mossgrum",
					"/api/v1/species/10000000-0000-4000-8000-000000000001/image",
					new SpeciesDtos.BaseAttributes(6, 2, 4), "MARSH", new SpeciesDtos.TraitView("STEADFAST", null), "COMMON"));

	@Autowired MockMvc mockMvc;
	@MockitoBean PlayerIdentityResolver identities;
	@MockitoBean PersonalCollectionService collection;

	@Test
	void listsOnlyTheResolvedCallersMonsters() throws Exception {
		when(identities.resolve(any())).thenReturn(PLAYER_ONE);
		when(collection.list(PLAYER_ONE)).thenReturn(new PersonalCollectionDtos.CollectionView(List.of(MONSTER)));
		mockMvc.perform(get("/api/v1/collection").with(jwt().jwt(token -> token.subject("issuer-subject-one"))))
				.andExpect(status().isOk()).andExpect(jsonPath("$.items[0].monsterId").value(MONSTER_ID.toString()))
				.andExpect(jsonPath("$.items[0].bond").value(1)).andExpect(jsonPath("$.items[0].species.name").value("Mossgrum"));
		verify(collection).list(PLAYER_ONE);
	}

	@Test
	void hidesAnotherPlayersMonsterAsNotFound() throws Exception {
		when(identities.resolve(any())).thenAnswer(invocation -> {
			org.springframework.security.oauth2.jwt.Jwt caller = invocation.getArgument(0);
			return caller.getSubject().endsWith("two") ? PLAYER_TWO : PLAYER_ONE;
		});
		when(collection.get(PLAYER_ONE, MONSTER_ID)).thenReturn(MONSTER);
		when(collection.get(PLAYER_TWO, MONSTER_ID)).thenThrow(new ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND));
		mockMvc.perform(get("/api/v1/collection/" + MONSTER_ID).with(jwt().jwt(token -> token.subject("issuer-subject-one"))))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/collection/" + MONSTER_ID).with(jwt().jwt(token -> token.subject("issuer-subject-two"))))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
	}

	@Test
	void allowsOnlyNicknameUpdateAndSanitizesIt() throws Exception {
		when(identities.resolve(any())).thenReturn(PLAYER_ONE);
		when(collection.changeNickname(PLAYER_ONE, MONSTER_ID, "José"))
				.thenReturn(new PersonalCollectionDtos.MonsterView(MONSTER_ID, "José", 1, MONSTER.obtainedAt(), MONSTER.species()));
		mockMvc.perform(patch("/api/v1/collection/" + MONSTER_ID).with(jwt())
					.contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"  José  \"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.nickname").value("José"))
				.andExpect(jsonPath("$.bond").value(1));
		verify(collection).changeNickname(PLAYER_ONE, MONSTER_ID, "José");
	}

	@Test
	void rejectsInvalidNicknameAndAnyAttemptToChangeBond() throws Exception {
		when(identities.resolve(any())).thenReturn(PLAYER_ONE);
		mockMvc.perform(patch("/api/v1/collection/" + MONSTER_ID).with(jwt())
					.contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\" \"}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		mockMvc.perform(patch("/api/v1/collection/" + MONSTER_ID).with(jwt())
					.contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"Hollow\",\"bond\":5}"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(patch("/api/v1/collection/" + MONSTER_ID).with(jwt())
					.contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"bad\\nname\"}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void onlyExplicitBrowserMethodsAndPathsAreAvailable() throws Exception {
		mockMvc.perform(get("/api/v1/unlisted").with(jwt())).andExpect(status().isForbidden());
		mockMvc.perform(patch("/api/v1/collection").with(jwt())).andExpect(status().isForbidden());
		mockMvc.perform(get("/api/v1/collection").with(jwt().jwt(token ->
				token.audience(List.of("collection-test", "service-internal"))))).andExpect(status().isForbidden());
		mockMvc.perform(get("/api/v1/collection/1-1-1-1-1").with(jwt())).andExpect(status().isBadRequest());
		org.mockito.Mockito.verifyNoInteractions(identities, collection);
	}

	@Test
	void rejectsAmbiguousAndUnsafeJsonBeforeLookup() throws Exception {
		for (String body : List.of("{\"nickname\":\"a\",\"nickname\":\"b\"}",
				"{\"nickname\":\"a\"} {}", "{\"nickname\":\"<script>\"}",
				"{\"nickname\":\"bad\\u202ename\"}", "{\"nickname\":\"bad\\n\"}")) {
			mockMvc.perform(patch("/api/v1/collection/" + MONSTER_ID).with(jwt())
						.contentType(MediaType.APPLICATION_JSON).content(body))
					.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
					.andExpect(jsonPath("$.trace").doesNotExist()).andExpect(jsonPath("$.exception").doesNotExist());
		}
		org.mockito.Mockito.verifyNoInteractions(identities, collection);
	}

	@Test
	void rejectsOversizeBodyWithSafeCorrelationId() throws Exception {
		mockMvc.perform(patch("/api/v1/collection/" + MONSTER_ID).with(jwt())
					.header("X-Correlation-ID", "invalid value").contentType(MediaType.APPLICATION_JSON)
					.content("x".repeat(16385)))
				.andExpect(status().is(413)).andExpect(jsonPath("$.code").value("PAYLOAD_TOO_LARGE"))
				.andExpect(jsonPath("$.correlationId").value(org.hamcrest.Matchers.not("invalid value")));
		org.mockito.Mockito.verifyNoInteractions(identities, collection);
	}

	@Test
	void unauthenticatedCollectionRequestReturnsShared401() throws Exception {
		mockMvc.perform(get("/api/v1/collection"))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
	}

	@Test
	void malformedMonsterIdReturns400() throws Exception {
		mockMvc.perform(get("/api/v1/collection/not-a-uuid").with(jwt()))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}
}
