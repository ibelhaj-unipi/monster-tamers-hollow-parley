package it.unipi.monstertamers.collectionservice;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import it.unipi.monstertamers.collectionservice.collection.TeamController;
import it.unipi.monstertamers.collectionservice.collection.TeamDtos;
import it.unipi.monstertamers.collectionservice.collection.TeamService;
import it.unipi.monstertamers.collectionservice.security.PlayerIdentityResolver;
import it.unipi.monstertamers.collectionservice.security.SecurityConfiguration;

@WebMvcTest(value = TeamController.class, properties = {
		"spring.security.oauth2.resourceserver.jwt.issuer-uri=https://identity.example.test/realm",
		"spring.security.oauth2.resourceserver.jwt.jwk-set-uri=https://identity.example.test/jwks",
		"spring.security.oauth2.resourceserver.jwt.audiences=collection-test"})
@ImportAutoConfiguration(ServletWebSecurityAutoConfiguration.class)
@Import({SecurityConfiguration.class, ApiExceptionHandler.class, ApiErrorWriter.class})
class TeamControllerTests {
	private static final UUID PLAYER_ID = UUID.fromString("30000000-0000-4000-8000-000000000001");
	private static final UUID MONSTER_ID = UUID.fromString("40000000-0000-4000-8000-000000000001");
	private static final UUID TEAM_ID = UUID.fromString("70000000-0000-4000-8000-000000000001");
	private static final TeamDtos.TeamView TEAM = new TeamDtos.TeamView(TEAM_ID, "Moon Guard", List.of(MONSTER_ID),
			0, true, List.of(), "v1.0", OffsetDateTime.parse("2026-11-29T10:00:00Z"),
			OffsetDateTime.parse("2026-11-29T10:00:00Z"));

	@Autowired MockMvc mockMvc;
	@MockitoBean PlayerIdentityResolver identities;
	@MockitoBean TeamService teams;

	@Test
	void createsTeamForTheResolvedCaller() throws Exception {
		when(identities.resolve(any())).thenReturn(PLAYER_ID);
		when(teams.create(PLAYER_ID, "Moon Guard", List.of(MONSTER_ID))).thenReturn(TEAM);

		mockMvc.perform(post("/api/v1/teams").with(jwt()).contentType(MediaType.APPLICATION_JSON)
					.content("{\"name\":\"Moon Guard\",\"monsterIds\":[\"" + MONSTER_ID + "\"]}"))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/v1/teams/" + TEAM_ID))
				.andExpect(jsonPath("$.teamId").value(TEAM_ID.toString()))
				.andExpect(jsonPath("$.monsterIds[0]").value(MONSTER_ID.toString()));
		verify(teams).create(PLAYER_ID, "Moon Guard", List.of(MONSTER_ID));
	}

	@Test
	void rejectsUnknownRequestFieldsAndMalformedMonsterIds() throws Exception {
		mockMvc.perform(post("/api/v1/teams").with(jwt()).contentType(MediaType.APPLICATION_JSON)
					.content("{\"name\":\"Moon Guard\",\"monsterIds\":[],\"playerId\":\"" + PLAYER_ID + "\"}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		mockMvc.perform(post("/api/v1/teams").with(jwt()).contentType(MediaType.APPLICATION_JSON)
					.content("{\"name\":\"Moon Guard\",\"monsterIds\":[\"bad\"]}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void anotherPlayersTeamIsNotFound() throws Exception {
		when(identities.resolve(any())).thenReturn(PLAYER_ID);
		when(teams.get(PLAYER_ID, TEAM_ID)).thenThrow(new ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND));
		mockMvc.perform(get("/api/v1/teams/" + TEAM_ID).with(jwt()))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
	}

	@Test
	void listsTheResolvedCallersTeams() throws Exception {
		when(identities.resolve(any())).thenReturn(PLAYER_ID);
		when(teams.list(PLAYER_ID)).thenReturn(new TeamDtos.TeamList(List.of(TEAM)));
		mockMvc.perform(get("/api/v1/teams").with(jwt()))
				.andExpect(status().isOk()).andExpect(jsonPath("$.items[0].teamId").value(TEAM_ID.toString()));
		verify(teams).list(PLAYER_ID);
	}

	@Test
	void replacesTeamNameAndDeletesOnlyThroughTheScopedService() throws Exception {
		when(identities.resolve(any())).thenReturn(PLAYER_ID);
		TeamDtos.TeamView renamed = new TeamDtos.TeamView(TEAM_ID, "New Name", TEAM.monsterIds(), 1, true,
				List.of(), "v1.0", TEAM.createdAt(), OffsetDateTime.parse("2026-11-29T10:01:00Z"));
		when(teams.update(PLAYER_ID, TEAM_ID, "New Name", true, null, false)).thenReturn(renamed);
		mockMvc.perform(put("/api/v1/teams/" + TEAM_ID).with(jwt()).contentType(MediaType.APPLICATION_JSON)
					.content("{\"name\":\"New Name\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.name").value("New Name"));
		mockMvc.perform(delete("/api/v1/teams/" + TEAM_ID).with(jwt())).andExpect(status().isNoContent());
		verify(teams).delete(PLAYER_ID, TEAM_ID);
	}

	@Test
	void unauthenticatedTeamRequestReturnsShared401() throws Exception {
		mockMvc.perform(get("/api/v1/teams"))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
	}
}
