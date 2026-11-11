package it.unipi.monstertamers.collectionservice;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.springframework.data.domain.PageImpl;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import it.unipi.monstertamers.collectionservice.collection.CollectionDtos;
import it.unipi.monstertamers.collectionservice.collection.CollectionService;
import it.unipi.monstertamers.collectionservice.collection.SpeciesController;
import it.unipi.monstertamers.collectionservice.persistence.Species;
import it.unipi.monstertamers.collectionservice.security.SecurityConfiguration;

@WebMvcTest(value = SpeciesController.class, properties = {
		"spring.security.oauth2.resourceserver.jwt.issuer-uri=https://identity.example.test/realm",
		"spring.security.oauth2.resourceserver.jwt.jwk-set-uri=https://identity.example.test/jwks",
		"spring.security.oauth2.resourceserver.jwt.audiences=collection-test"})
@ImportAutoConfiguration(ServletWebSecurityAutoConfiguration.class)
@Import({SecurityConfiguration.class, it.unipi.monstertamers.collectionservice.api.ApiExceptionHandler.class})
class SpeciesControllerTests {
	private static final UUID ID = UUID.fromString("10000000-0000-4000-8000-000000000001");
	private static final CollectionDtos.SpeciesView VIEW = new CollectionDtos.SpeciesView(
			ID, "Mossgrum", "Marsh monster", "/api/v1/species/10000000-0000-4000-8000-000000000001/image", 6, 2, 4, "COMMON");

	@Autowired MockMvc mockMvc;
	@MockitoBean CollectionService service;

	@Test
	void listsSpeciesWithPaginationAndDtoFields() throws Exception {
		when(service.catalogue(0, 20)).thenReturn(new PageImpl<>(List.of(VIEW)));
		mockMvc.perform(get("/api/v1/species").with(jwt()))
				.andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(ID.toString()))
				.andExpect(jsonPath("$.items[0].force").value(6)).andExpect(jsonPath("$.page").value(0));
	}

	@Test
	void rejectsInvalidPagination() throws Exception {
		mockMvc.perform(get("/api/v1/species?page=-1").with(jwt()))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value(400));
		mockMvc.perform(get("/api/v1/species?size=101").with(jwt()))
				.andExpect(status().isBadRequest());
	}

	@Test
	void readsSpeciesDetailsAndRejectsMalformedOrUnknownIds() throws Exception {
		when(service.species(ID)).thenReturn(VIEW);
		mockMvc.perform(get("/api/v1/species/" + ID).with(jwt()))
				.andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Mossgrum"));
		mockMvc.perform(get("/api/v1/species/not-a-uuid").with(jwt()))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.title").value("Bad Request"));
		UUID unknown = UUID.fromString("10000000-0000-4000-8000-000000000099");
		when(service.species(unknown)).thenThrow(new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Species not found"));
		mockMvc.perform(get("/api/v1/species/" + unknown).with(jwt()))
				.andExpect(status().isNotFound());
	}

	@Test
	void servesAllowListedSpeciesSvgWithCacheAndContentTypeHeaders() throws Exception {
		Species entity = org.mockito.Mockito.mock(Species.class);
		when(entity.getImageReference()).thenReturn("catalogue/mossgrum.svg");
		when(service.speciesEntity(ID)).thenReturn(entity);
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
		when(service.speciesEntity(ID)).thenReturn(entity);
		UUID unknown = UUID.fromString("10000000-0000-4000-8000-000000000099");
		when(service.speciesEntity(unknown)).thenThrow(new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Species not found"));
		mockMvc.perform(get("/api/v1/species/" + ID + "/image").with(jwt()))
				.andExpect(status().isNotFound());
		mockMvc.perform(get("/api/v1/species/" + unknown + "/image").with(jwt()))
				.andExpect(status().isNotFound());
		mockMvc.perform(get("/api/v1/species/not-a-uuid/image").with(jwt()))
				.andExpect(status().isBadRequest());
	}

	@Test
	void requiresAuthenticationForEveryCatalogueRoute() throws Exception {
		mockMvc.perform(get("/api/v1/species")).andExpect(status().isUnauthorized());
	}
}
