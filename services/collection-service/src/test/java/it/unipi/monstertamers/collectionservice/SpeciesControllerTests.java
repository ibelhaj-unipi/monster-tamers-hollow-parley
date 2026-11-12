package it.unipi.monstertamers.collectionservice;

import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import it.unipi.monstertamers.collectionservice.api.ApiErrorWriter;
import it.unipi.monstertamers.collectionservice.api.ApiExceptionHandler;
import it.unipi.monstertamers.collectionservice.collection.SpeciesCatalogueService;
import it.unipi.monstertamers.collectionservice.collection.SpeciesDtos;
import it.unipi.monstertamers.collectionservice.persistence.Species;
import it.unipi.monstertamers.collectionservice.security.SecurityConfiguration;

@WebMvcTest(value = it.unipi.monstertamers.collectionservice.collection.SpeciesController.class, properties = {
		"spring.security.oauth2.resourceserver.jwt.issuer-uri=https://identity.example.test/realm",
		"spring.security.oauth2.resourceserver.jwt.jwk-set-uri=https://identity.example.test/jwks",
		"spring.security.oauth2.resourceserver.jwt.audiences=collection-test"})
@ImportAutoConfiguration(ServletWebSecurityAutoConfiguration.class)
@Import({SecurityConfiguration.class, ApiExceptionHandler.class, ApiErrorWriter.class})
class SpeciesControllerTests {
	private static final UUID ID = UUID.fromString("10000000-0000-4000-8000-000000000001");
	private static final SpeciesDtos.SpeciesView VIEW = new SpeciesDtos.SpeciesView(ID, "v1.0", "Mossgrum",
			"/api/v1/species/10000000-0000-4000-8000-000000000001/image",
			new SpeciesDtos.BaseAttributes(6, 2, 4), "MARSH", new SpeciesDtos.TraitView("STEADFAST", null), "COMMON");

	@Autowired MockMvc mockMvc;
	@MockitoBean SpeciesCatalogueService service;

	@Test
	void listsSpeciesUsingTheLimitCursorContract() throws Exception {
		when(service.list(2, null)).thenReturn(new SpeciesCatalogueService.SpeciesPage(List.of(VIEW), "opaque-next"));
		mockMvc.perform(get("/api/v1/species?limit=2").with(jwt()))
				.andExpect(status().isOk()).andExpect(jsonPath("$.items[0].speciesId").value(ID.toString()))
				.andExpect(jsonPath("$.items[0].speciesVersion").value("v1.0"))
				.andExpect(jsonPath("$.items[0].baseAttributes.force").value(6))
				.andExpect(jsonPath("$.items[0].habitat").value("MARSH"))
				.andExpect(jsonPath("$.items[0].trait.kind").value("STEADFAST"))
				.andExpect(jsonPath("$.nextCursor").value("opaque-next"));
	}

	@Test
	void rejectsInvalidLimitAndCursorWithSharedErrorShape() throws Exception {
		mockMvc.perform(get("/api/v1/species").with(jwt()))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		mockMvc.perform(get("/api/v1/species?limit=0").with(jwt()))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
				.andExpect(jsonPath("$.retryable").value(false)).andExpect(jsonPath("$.correlationId").isNotEmpty());
		when(service.list(2, "bad-cursor")).thenThrow(new org.springframework.web.server.ResponseStatusException(
				org.springframework.http.HttpStatus.BAD_REQUEST));
		mockMvc.perform(get("/api/v1/species?limit=2&cursor=bad-cursor").with(jwt()))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void readsSpeciesDetailsAndRejectsMalformedOrUnknownIds() throws Exception {
		when(service.get(ID)).thenReturn(VIEW);
		mockMvc.perform(get("/api/v1/species/" + ID).with(jwt()))
				.andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Mossgrum"));
		mockMvc.perform(get("/api/v1/species/not-a-uuid").with(jwt()))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		UUID unknown = UUID.fromString("10000000-0000-4000-8000-000000000099");
		when(service.get(unknown)).thenThrow(new org.springframework.web.server.ResponseStatusException(
				org.springframework.http.HttpStatus.NOT_FOUND));
		mockMvc.perform(get("/api/v1/species/" + unknown).with(jwt()))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
	}

	@Test
	void servesAllowListedSpeciesSvgWithCacheAndContentTypeHeaders() throws Exception {
		Species entity = org.mockito.Mockito.mock(Species.class);
		when(entity.getImageReference()).thenReturn("catalogue/mossgrum.svg");
		when(service.getEntity(ID)).thenReturn(entity);
		mockMvc.perform(get("/api/v1/species/" + ID + "/image").with(jwt()))
				.andExpect(status().isOk()).andExpect(header().string("Content-Type", "image/svg+xml"))
				.andExpect(header().string("Cache-Control", "max-age=86400, public"))
				.andExpect(header().string("X-Content-Type-Options", "nosniff"))
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().contentType(MediaType.parseMediaType("image/svg+xml")))
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().string(org.hamcrest.Matchers.containsString("<svg")));
	}

	@Test
	void rejectsMissingOrUnsafeSpeciesImage() throws Exception {
		Species entity = org.mockito.Mockito.mock(Species.class);
		when(entity.getImageReference()).thenReturn("catalogue/../../application.yml");
		when(service.getEntity(ID)).thenReturn(entity);
		UUID unknown = UUID.fromString("10000000-0000-4000-8000-000000000099");
		when(service.getEntity(unknown)).thenThrow(new org.springframework.web.server.ResponseStatusException(
				org.springframework.http.HttpStatus.NOT_FOUND));
		mockMvc.perform(get("/api/v1/species/" + ID + "/image").with(jwt()))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
		mockMvc.perform(get("/api/v1/species/" + unknown + "/image").with(jwt()))
				.andExpect(status().isNotFound());
		mockMvc.perform(get("/api/v1/species/not-a-uuid/image").with(jwt()))
				.andExpect(status().isBadRequest());
	}

	@Test
	void requiresAuthenticationAndReturnsSharedErrorShape() throws Exception {
		mockMvc.perform(get("/api/v1/species?limit=1"))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
				.andExpect(jsonPath("$.message").isNotEmpty()).andExpect(jsonPath("$.retryable").value(false))
				.andExpect(jsonPath("$.correlationId").isNotEmpty());
	}

	@Test
	void deniesFormerEffectRoutesToUsersAndServiceTokensUntilContractIsEnabled() throws Exception {
		mockMvc.perform(post("/api/v1/internal/players/" + UUID.randomUUID() + "/monsters").with(jwt()))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(get("/api/v1/internal/players/" + UUID.randomUUID() + "/team")
					.with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_collection:team-snapshot:read"))))
				.andExpect(status().isForbidden());
		verifyNoInteractions(service);
	}

	@Test
	void collectionAndTeamOwnerRoutesStayUnavailableUntilPlayerIdentityMappingExists() throws Exception {
		mockMvc.perform(get("/api/v1/collection/me").with(jwt().jwt(token -> token.claim("player_id", UUID.randomUUID().toString()))))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
		mockMvc.perform(get("/api/v1/teams/me").with(jwt().jwt(token -> token.claim("player_id", UUID.randomUUID().toString()))))
				.andExpect(status().isNotFound());
		verifyNoInteractions(service);
	}
}
