package it.unipi.monstertamers.collectionservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static it.unipi.monstertamers.collectionservice.EncounterTestIssuer.AUDIENCES;
import static it.unipi.monstertamers.collectionservice.EncounterTestIssuer.CLIENT;
import static it.unipi.monstertamers.collectionservice.EncounterTestIssuer.ISSUER;
import static it.unipi.monstertamers.collectionservice.EncounterTestIssuer.READ;
import static it.unipi.monstertamers.collectionservice.EncounterTestIssuer.SUBJECT;
import static it.unipi.monstertamers.collectionservice.EncounterTestIssuer.WRITE;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import it.unipi.monstertamers.collectionservice.persistence.ObtainedSource;
import it.unipi.monstertamers.collectionservice.persistence.OwnedMonster;
import it.unipi.monstertamers.collectionservice.persistence.OwnedMonsterRepository;
import it.unipi.monstertamers.collectionservice.persistence.Species;
import it.unipi.monstertamers.collectionservice.persistence.SpeciesRepository;
import it.unipi.monstertamers.collectionservice.persistence.Team;
import it.unipi.monstertamers.collectionservice.persistence.TeamMember;
import it.unipi.monstertamers.collectionservice.persistence.TeamMemberRepository;
import it.unipi.monstertamers.collectionservice.persistence.TeamRepository;
import it.unipi.monstertamers.collectionservice.collection.OnboardingSource;
import it.unipi.monstertamers.collectionservice.collection.OnboardingSourceClient;
import it.unipi.monstertamers.collectionservice.collection.PersonalCollectionService;
import it.unipi.monstertamers.collectionservice.collection.StarterGrantDtos;
import it.unipi.monstertamers.collectionservice.collection.StarterGrantService;
import it.unipi.monstertamers.collectionservice.collection.TeamService;
import it.unipi.monstertamers.collectionservice.persistence.StarterGrantReceiptRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class CollectionRepositoryConstraintTests {
	private static final String SNAPSHOT = "/internal/players/{playerId}/teams/{teamId}/snapshot";
	private static final String GRANT = "/internal/players/{playerId}/monsters/grant";
	private static EncounterTestIssuer issuer;

	@BeforeAll
	static void startIssuer() throws Exception {
		issuer = new EncounterTestIssuer();
	}

	@AfterAll
	static void stopIssuer() {
		if (issuer != null) issuer.close();
	}

	private static final String POSTGRES_IMAGE =
			"postgres:16.10-alpine3.22@sha256:029660641a0cfc575b14f336ba448fb8a75fd595d42e1fa316b9fb4378742297";
	private static final String MIGRATION_USER = "collection_migrator";
	private static final String MIGRATION_PASSWORD = "migration-test-password";
	private static final String RUNTIME_USER = "collection_runtime";
	private static final String RUNTIME_PASSWORD = "runtime-test-password";

	@Container
	static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
			DockerImageName.parse(POSTGRES_IMAGE).asCompatibleSubstituteFor("postgres"))
			.withDatabaseName("collection_db")
			.withUsername("collection_bootstrap")
			.withPassword("bootstrap-test-password")
			.withInitScript("db/init-collection-roles.sql");

	@Autowired
	private SpeciesRepository speciesRepository;

	@Autowired
	private OwnedMonsterRepository ownedMonsterRepository;

	@Autowired
	private TeamRepository teamRepository;

	@Autowired
	private TeamMemberRepository teamMemberRepository;

	@Autowired
	private TransactionTemplate transactions;

	@Autowired
	private StarterGrantService starterGrantService;

	@Autowired
	private TeamService teamService;

	@Autowired
	private StarterGrantReceiptRepository starterGrantReceiptRepository;

	@Autowired
	private PersonalCollectionService personalCollectionService;

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private OnboardingSourceClient onboardingSourceClient;

	@DynamicPropertySource
	static void configureRuntime(DynamicPropertyRegistry registry) {
		registry.add("COLLECTION_OIDC_ISSUER", () -> ISSUER);
		registry.add("COLLECTION_OIDC_JWK_SET_URI", () -> issuer.jwksUri());
		registry.add("COLLECTION_TEAM_SNAPSHOT_CALLER_AZP", () -> CLIENT);
		registry.add("COLLECTION_TEAM_SNAPSHOT_CALLER_SUB", () -> SUBJECT);
		registry.add("COLLECTION_OIDC_AUDIENCE", () -> "collection-service-test");
		registry.add("collection.security.internal-audience", () -> "service-internal-test");
		registry.add("collection.security.starter-caller-azp", () -> "player-service-test");
		registry.add("collection.security.starter-enabled", () -> true);
		registry.add("collection.security.jwks-certificate-sha256", () -> "a".repeat(64));
		registry.add("collection.player.tls.certificate-sha256", () -> "b".repeat(64));
		registry.add("collection.player.tls.identity-certificate-sha256", () -> "c".repeat(64));
		registry.add("collection.security.starter-caller-sub", () -> "service-account-player-test");
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", () -> RUNTIME_USER);
		registry.add("spring.datasource.password", () -> RUNTIME_PASSWORD);
		registry.add("spring.flyway.enabled", () -> "true");
		registry.add("spring.flyway.url", POSTGRES::getJdbcUrl);
		registry.add("spring.flyway.user", () -> MIGRATION_USER);
		registry.add("spring.flyway.password", () -> MIGRATION_PASSWORD);
		registry.add("spring.flyway.default-schema", () -> "collection_service");
		registry.add("spring.flyway.schemas", () -> "collection_service");
		registry.add("spring.flyway.placeholders.runtime-role", () -> RUNTIME_USER);
		registry.add("collection.team.max-teams", () -> 5);
	}

	@Test
	void missingPlayerOnboardingSourceIsForbiddenThroughProviderAndPersistsNothing() throws Exception {
		UUID playerId = UUID.randomUUID();
		org.mockito.Mockito.when(onboardingSourceClient.read(playerId)).thenThrow(
				new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN,
						"Player onboarding source does not authorize this grant"));
		String body = "{\"grantId\":\"50000000-0000-4000-8000-000000000001\",\"rulesVersion\":\"v1.0\","
				+ "\"starterPolicyDigest\":\"74b5c2155886f520e9dd24b5ae1dba9681386d521d46425f961a0ebfc5d7c586\"}";

		mockMvc.perform(put("/internal/v1/players/" + playerId + "/starter-grant").secure(true)
					.with(SecurityMockMvcRequestPostProcessors.jwt()
							.jwt(token -> token.subject("service-account-player-test").claim("azp", "player-service-test")
									.claim("scope", "collection:starter-grant:write")
									.audience(java.util.List.of("collection-service-test", "service-internal-test")))
							.authorities(new SimpleGrantedAuthority("SCOPE_collection:starter-grant:write")))
					.contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));

		org.mockito.Mockito.verify(onboardingSourceClient).read(playerId);
		assertThat(starterGrantReceiptRepository.findByPlayerId(playerId)).isEmpty();
		assertThat(ownedMonsterRepository.findAllByPlayerIdOrderByObtainedAtAsc(playerId)).isEmpty();
	}

	@Test
	void proposalSeedLoadsTenSpeciesWithDistinctTraits() {
		var species = speciesRepository.findAll();

		assertThat(species).hasSize(10);
		assertThat(species).extracting(Species::getName).doesNotHaveDuplicates();
		assertThat(species).extracting(item -> item.getForce() + ":" + item.getCunning() + ":" + item.getEmpathy())
				.doesNotHaveDuplicates();
		assertThat(species).allSatisfy(item -> {
			assertThat(item.getDescription()).isNotBlank();
			assertThat(item.getImageReference()).startsWith("catalogue/");
			assertThat(item.getSpeciesVersion()).isEqualTo("v1.0");
			assertThat(item.getHabitat()).isNotBlank();
			assertThat(item.getTrait()).isNotBlank();
			assertThat(item.getRarity()).isNotNull();
			assertThat(item.getCreatedAt()).isNotNull();
		});
	}

	@Test
	void rejectsDuplicateSpeciesNameAndTraitsOutsideZeroToTen() {
		assertThatThrownBy(() -> insertSpecies("Mossgrum", 1, 1, 1)).isInstanceOf(SQLException.class);
		assertThatThrownBy(() -> insertSpecies("ForceHigh", 11, 0, 0)).isInstanceOf(SQLException.class);
		assertThatThrownBy(() -> insertSpecies("ForceLow", -1, 0, 0)).isInstanceOf(SQLException.class);
		assertThatThrownBy(() -> insertSpecies("CunningHigh", 0, 11, 0)).isInstanceOf(SQLException.class);
		assertThatThrownBy(() -> insertSpecies("EmpathyLow", 0, 0, -1)).isInstanceOf(SQLException.class);
	}

	@Test
	void rejectsOwnedMonsterWhoseSpeciesDoesNotExist() {
		assertThatThrownBy(() -> insertOwnedWithUnknownSpecies(UUID.randomUUID(), UUID.randomUUID()))
				.isInstanceOf(SQLException.class);
	}

	@Test
	void acceptsBondBoundsAndRejectsValuesOutsideOneToFive() {
		saveOwned(new OwnedMonster(UUID.randomUUID(), UUID.randomUUID(), mossgrum(), null, 1,
				OffsetDateTime.now(), ObtainedSource.STARTER, null));
		saveOwned(new OwnedMonster(UUID.randomUUID(), UUID.randomUUID(), quillwick(), null, 5,
				OffsetDateTime.now(), ObtainedSource.STARTER, null));
		assertThatThrownBy(() -> saveOwned(new OwnedMonster(
				UUID.randomUUID(), UUID.randomUUID(), mossgrum(), null, 0,
				OffsetDateTime.now(), ObtainedSource.STARTER, null)))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> saveOwned(new OwnedMonster(
				UUID.randomUUID(), UUID.randomUUID(), mossgrum(), null, -1,
				OffsetDateTime.now(), ObtainedSource.STARTER, null)))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> saveOwned(new OwnedMonster(
				UUID.randomUUID(), UUID.randomUUID(), mossgrum(), null, 6,
				OffsetDateTime.now(), ObtainedSource.STARTER, null)))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void runtimeCanUpdateNicknameButCannotUpdateBond() {
		OwnedMonster monster = saveOwned(owned(UUID.randomUUID(), mossgrum(), null));
		transactions.executeWithoutResult(status -> personalCollectionService.changeNickname(
				monster.getPlayerId(), monster.getId(), "Riverlight"));
		OwnedMonster updated = ownedMonsterRepository.findById(monster.getId()).orElseThrow();
		assertThat(updated.getNickname()).isEqualTo("Riverlight");
		assertThat(updated.getBond()).isEqualTo(1);
		assertThat(updated.getEntryVersion()).isEqualTo(1);
		try (Connection connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(), RUNTIME_USER, RUNTIME_PASSWORD);
				PreparedStatement statement = connection.prepareStatement(
						"UPDATE collection_service.owned_monster SET bond = 5 WHERE id = ?")) {
			statement.setObject(1, monster.getId());
			assertThatThrownBy(statement::executeUpdate).isInstanceOf(SQLException.class);
		}
		catch (SQLException exception) {
			throw new AssertionError(exception);
		}
	}

	@Test
	void rejectsDuplicatePlayerSpeciesOwnershipButAllowsAnotherPlayersUnlock() {
		UUID playerId = UUID.randomUUID();
		UUID otherPlayerId = UUID.randomUUID();
		saveOwned(owned(playerId, mossgrum(), "reward-1"));
		saveOwned(owned(otherPlayerId, mossgrum(), "different-source"));

		assertThatThrownBy(() -> saveOwned(owned(playerId, mossgrum(), "different-source")))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThat(ownedMonsterRepository.findAll())
				.filteredOn(monster -> playerId.equals(monster.getPlayerId()) || otherPlayerId.equals(monster.getPlayerId()))
				.hasSize(2);
	}

	@Test
	void starterGrantIsIdempotentUnderConcurrentCalls() throws Exception {
		UUID playerId = UUID.randomUUID();
		UUID grantId = UUID.randomUUID();
		StarterGrantDtos.StarterRequest request = new StarterGrantDtos.StarterRequest(grantId, "v1.0",
				"74b5c2155886f520e9dd24b5ae1dba9681386d521d46425f961a0ebfc5d7c586");
		org.mockito.Mockito.when(onboardingSourceClient.read(playerId)).thenReturn(new OnboardingSource(playerId, grantId,
				"v1.0", request.starterPolicyDigest(), true, true));

		var gate = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var first = executor.submit(() -> { gate.await(); return starterGrantService.grant(playerId, request); });
			var second = executor.submit(() -> { gate.await(); return starterGrantService.grant(playerId, request); });
			gate.countDown();
			var firstResult = first.get(20, TimeUnit.SECONDS);
			var secondResult = second.get(20, TimeUnit.SECONDS);
			assertThat(firstResult.receipt()).isEqualTo(secondResult.receipt());
			var persistedReceipt = starterGrantReceiptRepository.findByPlayerId(playerId).orElseThrow();
			assertThat(firstResult.receipt()).isEqualTo(StarterGrantDtos.Receipt.from(persistedReceipt));
			assertThat(firstResult.receipt().committedAt().getNano() % 1_000).isZero();
			assertThat(java.util.List.of(firstResult.created(), secondResult.created())).containsExactlyInAnyOrder(true, false);
		}
		assertThat(ownedMonsterRepository.findAllByPlayerIdOrderByObtainedAtAsc(playerId)).hasSize(3);
		assertThat(starterGrantReceiptRepository.findByPlayerId(playerId)).isPresent()
				.get().extracting(receipt -> receipt.getGrantId()).isEqualTo(grantId);
	}

	@Test
	void concurrentCreatesCannotBothTakeTheLastTeamSlot() throws Exception {
		OwnedMonster monster = saveOwned(owned(UUID.randomUUID(), mossgrum(), null));
		UUID playerId = monster.getPlayerId();
		List<UUID> monsterIds = List.of(monster.getId());
		for (int i = 1; i <= 4; i++) {
			teamService.create(playerId, "Team " + i, monsterIds);
		}
		CountDownLatch start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var first = executor.submit(() -> {
				start.await();
				return createTeamStatus(playerId, "Last Team A", monsterIds);
			});
			var second = executor.submit(() -> {
				start.await();
				return createTeamStatus(playerId, "Last Team B", monsterIds);
			});
			start.countDown();
			assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
					.containsExactlyInAnyOrder(HttpStatus.CREATED, HttpStatus.CONFLICT);
		}
		assertThat(teamService.list(playerId).items()).hasSize(5);
	}

	private HttpStatus createTeamStatus(UUID playerId, String name, List<UUID> monsterIds) {
		try {
			teamService.create(playerId, name, monsterIds);
			return HttpStatus.CREATED;
		}
		catch (ResponseStatusException exception) {
			return HttpStatus.valueOf(exception.getStatusCode().value());
		}
	}

	@Test
	void retryAfterLostAcknowledgementReturnsThePersistedReceiptWithoutPlayer() throws Exception {
		UUID playerId = UUID.randomUUID();
		UUID grantId = UUID.randomUUID();
		String body = "{\"grantId\":\"" + grantId + "\",\"rulesVersion\":\"v1.0\","
				+ "\"starterPolicyDigest\":\"74b5c2155886f520e9dd24b5ae1dba9681386d521d46425f961a0ebfc5d7c586\"}";
		org.mockito.Mockito.when(onboardingSourceClient.read(playerId)).thenReturn(new OnboardingSource(playerId, grantId,
				"v1.0", "74b5c2155886f520e9dd24b5ae1dba9681386d521d46425f961a0ebfc5d7c586", true, true));

		var firstResponse = mockMvc.perform(put("/internal/v1/players/" + playerId + "/starter-grant").secure(true)
				.with(SecurityMockMvcRequestPostProcessors.jwt()
						.jwt(token -> token.subject("service-account-player-test").claim("azp", "player-service-test")
								.claim("scope", "collection:starter-grant:write")
								.audience(java.util.List.of("collection-service-test", "service-internal-test")))
						.authorities(new SimpleGrantedAuthority("SCOPE_collection:starter-grant:write")))
				.contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isCreated()).andReturn();
		org.mockito.Mockito.when(onboardingSourceClient.read(playerId)).thenThrow(
				new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE));
		var replayResponse = mockMvc.perform(put("/internal/v1/players/" + playerId + "/starter-grant").secure(true)
				.with(SecurityMockMvcRequestPostProcessors.jwt()
						.jwt(token -> token.subject("service-account-player-test").claim("azp", "player-service-test")
								.claim("scope", "collection:starter-grant:write")
								.audience(java.util.List.of("collection-service-test", "service-internal-test")))
						.authorities(new SimpleGrantedAuthority("SCOPE_collection:starter-grant:write")))
				.contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isOk()).andReturn();
		assertThat(replayResponse.getResponse().getContentAsString())
				.isEqualTo(firstResponse.getResponse().getContentAsString());
		var persistedReceipt = starterGrantReceiptRepository.findByPlayerId(playerId).orElseThrow();
		String replayTimestamp = com.jayway.jsonpath.JsonPath.read(replayResponse.getResponse().getContentAsString(),
				"$.committedAt");
		assertThat(OffsetDateTime.parse(replayTimestamp).toInstant())
				.isEqualTo(persistedReceipt.getCommittedAt().toInstant());
		assertThat(persistedReceipt.getCommittedAt().getNano() % 1_000).isZero();
		org.mockito.Mockito.verify(onboardingSourceClient, org.mockito.Mockito.times(1)).read(playerId);
		assertThat(ownedMonsterRepository.findAllByPlayerIdOrderByObtainedAtAsc(playerId)).hasSize(3);
		assertThat(starterGrantReceiptRepository.findByPlayerId(playerId)).isPresent();
	}

	@Test
	void rejectsDuplicateMonsterOrPositionInOneTeamAndMissingForeignKeys() {
		OwnedMonster first = saveOwned(owned(UUID.randomUUID(), mossgrum(), null));
		OwnedMonster second = saveOwned(owned(first.getPlayerId(), quillwick(), null));
		Team team = saveTeam(new Team(UUID.randomUUID(), first.getPlayerId(), "First draft",
				OffsetDateTime.now(), OffsetDateTime.now()));
		saveMember(new TeamMember(team, first, 1));

		assertThatThrownBy(() -> insertDuplicateTeamMember(team, first, 2)).isInstanceOf(SQLException.class);
		assertThatThrownBy(() -> saveMember(new TeamMember(team, second, 1)))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> saveMember(new TeamMember(team, second, 0)))
				.isInstanceOf(DataIntegrityViolationException.class);

		Team otherTeam = saveTeam(new Team(UUID.randomUUID(), first.getPlayerId(), "Second draft",
				OffsetDateTime.now(), OffsetDateTime.now()));
		assertThat(saveMember(new TeamMember(otherTeam, first, 1)).getOwnedMonster().getId())
				.isEqualTo(first.getId());

		OwnedMonster foreignOwner = saveOwned(owned(UUID.randomUUID(), dunekit(), null));
		assertThatThrownBy(() -> saveMember(new TeamMember(team, foreignOwner, 2)))
				.isInstanceOf(DataIntegrityViolationException.class);

		assertThatThrownBy(() -> insertTeamMember(UUID.randomUUID(), second.getId(), team.getPlayerId(), 2))
				.isInstanceOf(SQLException.class);
		assertThatThrownBy(() -> insertTeamMember(team.getId(), UUID.randomUUID(), team.getPlayerId(), 2))
				.isInstanceOf(SQLException.class);
	}

	@Test
	void rejectsCorrectEncounterClaimsSignedWithAnUntrustedKey() throws Exception {
		try (var untrusted = new EncounterTestIssuer()) {
			mockMvc.perform(get(SNAPSHOT, UUID.randomUUID(), UUID.randomUUID()).secure(true)
						.header("Authorization", untrusted.encounter(READ)))
					.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
		}
	}

	@Test
	void internalRoutesRejectPlayerTokensAndEnforceServiceClaimsAndScope() throws Exception {
		UUID player = UUID.randomUUID();
		String body = grantBody(mossgrum().getId(), "encounter-1");
		String browser = issuer.bearer("browser", player.toString(), List.of("collection-service-test"), "openid");
		for (String token : List.of(browser, issuer.bearer(CLIENT, player.toString(), AUDIENCES, READ + " " + WRITE),
				issuer.bearer("browser", SUBJECT, AUDIENCES, READ + " " + WRITE),
				issuer.bearer(CLIENT, SUBJECT, List.of("collection-service-test"), READ + " " + WRITE),
				issuer.encounter("openid"))) {
			mockMvc.perform(get(SNAPSHOT, player, UUID.randomUUID()).secure(true).header("Authorization", token))
					.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
			mockMvc.perform(post(GRANT, player).secure(true).header("Authorization", token)
					.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
		}
		mockMvc.perform(post(GRANT, player).secure(true).header("Authorization", issuer.encounter(READ))
				.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
		mockMvc.perform(get(SNAPSHOT, player, UUID.randomUUID()).secure(true)
				.header("Authorization", issuer.encounter(WRITE))).andExpect(status().isForbidden());
		mockMvc.perform(post(GRANT, player).header("Authorization", issuer.encounter(WRITE))
				.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
		mockMvc.perform(get(SNAPSHOT, player, UUID.randomUUID()).secure(true)).andExpect(status().isUnauthorized());
		mockMvc.perform(post(GRANT, player).secure(true)).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/v1" + GRANT, player).secure(true).header("Authorization", issuer.encounter(WRITE)))
				.andExpect(status().isForbidden());
		assertThat(ownedMonsterRepository.findAllByPlayerIdOrderByObtainedAtAsc(player)).isEmpty();
	}

	@Test
	void encounterReadsOrderedVersionedSnapshotOnlyForTheRightPlayerAndValidMembers() throws Exception {
		UUID player = UUID.randomUUID();
		Species species = mossgrum();
		var first = saveOwned(owned(player, species, null));
		var second = saveOwned(owned(player, quillwick(), null));
		var team = teamService.create(player, "Moon Guard", List.of(first.getId(), second.getId()));
		String token = issuer.encounter(READ);
		mockMvc.perform(get(SNAPSHOT, player, team.teamId()).secure(true).header("Authorization", token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.playerId").value(player.toString()))
				.andExpect(jsonPath("$.teamId").value(team.teamId().toString()))
				.andExpect(jsonPath("$.teamVersion").value((int) team.teamVersion()))
				.andExpect(jsonPath("$.members[0].monsterId").value(first.getId().toString()))
				.andExpect(jsonPath("$.members[0].speciesId").value(species.getId().toString()))
				.andExpect(jsonPath("$.members[0].baseAttributes.force").value(6))
				.andExpect(jsonPath("$.members[0].baseAttributes.cunning").value(2))
				.andExpect(jsonPath("$.members[0].baseAttributes.empathy").value(4))
				.andExpect(jsonPath("$.members[0].bond").value(1))
				.andExpect(jsonPath("$.members[1].monsterId").value(second.getId().toString()));
		mockMvc.perform(get(SNAPSHOT, UUID.randomUUID(), team.teamId()).secure(true).header("Authorization", token))
				.andExpect(status().isNotFound());
		transactions.executeWithoutResult(status -> teamMemberRepository.deleteAllByTeam_Id(team.teamId()));
		mockMvc.perform(get(SNAPSHOT, player, team.teamId()).secure(true).header("Authorization", token))
				.andExpect(status().isConflict());
	}

	@Test
	void concurrentRewardGrantsAndReplayReturnOneImmutablePlayerScopedResult() throws Exception {
		UUID player = UUID.randomUUID();
		UUID species = mossgrum().getId();
		String body = grantBody(species, "encounter-1");
		var gate = new CountDownLatch(1);
		String original;
		try (var executor = Executors.newFixedThreadPool(2)) {
			var a = executor.submit(() -> { gate.await(); return grant(player, body).andReturn().getResponse(); });
			var b = executor.submit(() -> { gate.await(); return grant(player, body).andReturn().getResponse(); });
			gate.countDown();
			var first = a.get(20, TimeUnit.SECONDS);
			var second = b.get(20, TimeUnit.SECONDS);
			assertThat(List.of(first.getStatus(), second.getStatus())).containsExactlyInAnyOrder(201, 200);
			original = first.getContentAsString();
			assertThat(second.getContentAsString()).isEqualTo(original);
		}
		var rows = ownedMonsterRepository.findAllByPlayerIdOrderByObtainedAtAsc(player);
		assertThat(rows).hasSize(1);
		var monster = rows.getFirst();
		assertThat(monster.getSourceReference()).isEqualTo("encounter-1");
		assertThat(monster.getObtainedSource()).isEqualTo(ObtainedSource.REWARD);
		personalCollectionService.changeNickname(player, monster.getId(), "Riverlight");
		var replay = grant(player, body).andExpect(status().isOk())
				.andExpect(jsonPath("$.monsterId").value(monster.getId().toString()))
				.andExpect(jsonPath("$.speciesId").value(species.toString()))
				.andExpect(jsonPath("$.playerId").value(player.toString())).andReturn();
		assertThat(replay.getResponse().getContentAsString()).isEqualTo(original);
		grant(player, grantBody(quillwick().getId(), "encounter-1")).andExpect(status().isConflict());
		grant(player, grantBody(species, "encounter-2")).andExpect(status().isConflict());
		grant(UUID.randomUUID(), body).andExpect(status().isCreated());
		assertThat(ownedMonsterRepository.findAllByPlayerIdOrderByObtainedAtAsc(player)).hasSize(1);
	}

	@Test
	void rewardRejectsUnknownSpeciesAndMissingOrInvalidKeysWithoutWriting() throws Exception {
		UUID player = UUID.randomUUID();
		UUID species = mossgrum().getId();
		grant(player, grantBody(UUID.randomUUID(), "encounter-1")).andExpect(status().isNotFound());
		grant(player, "{\"speciesId\":\"" + species + "\"}").andExpect(status().isBadRequest());
		grant(player, grantBody(species, "  ")).andExpect(status().isBadRequest());
		grant(player, grantBody(species, "line\\nbreak")).andExpect(status().isBadRequest());
		grant(player, grantBody(species, "x".repeat(256))).andExpect(status().isBadRequest());
		assertThat(ownedMonsterRepository.findAllByPlayerIdOrderByObtainedAtAsc(player)).isEmpty();
	}

	private org.springframework.test.web.servlet.ResultActions grant(UUID player, String body) throws Exception {
		return mockMvc.perform(post(GRANT, player).secure(true).header("Authorization", issuer.encounter(WRITE))
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private static String grantBody(UUID species, String key) {
		return "{\"speciesId\":\"" + species + "\",\"idempotencyKey\":\"" + key + "\"}";
	}

	private Species mossgrum() {
		return speciesRepository.findByName("Mossgrum").orElseThrow();
	}

	private Species quillwick() {
		return speciesRepository.findByName("Quillwick").orElseThrow();
	}

	private Species glimmoth() {
		return speciesRepository.findByName("Glimmoth").orElseThrow();
	}

	private Species dunekit() {
		return speciesRepository.findByName("Dunekit").orElseThrow();
	}

	private OwnedMonster owned(UUID playerId, Species species, String sourceReference) {
		return new OwnedMonster(UUID.randomUUID(), playerId, species, null, 1,
				OffsetDateTime.now(), ObtainedSource.REWARD, sourceReference);
	}

	private OwnedMonster saveOwned(OwnedMonster monster) {
		return transactions.execute(status -> ownedMonsterRepository.saveAndFlush(monster));
	}

	private Team saveTeam(Team team) {
		return transactions.execute(status -> teamRepository.saveAndFlush(team));
	}

	private TeamMember saveMember(TeamMember member) {
		return transactions.execute(status -> teamMemberRepository.saveAndFlush(member));
	}

	private void insertSpecies(String name, int force, int cunning, int empathy) throws SQLException {
		try (Connection connection = DriverManager.getConnection(
				POSTGRES.getJdbcUrl(), MIGRATION_USER, MIGRATION_PASSWORD);
				PreparedStatement statement = connection.prepareStatement("""
						INSERT INTO collection_service.species
						    (id, name, description, image_reference, force, cunning, empathy, rarity, habitat, trait)
						VALUES (?, ?, 'Constraint probe', 'catalogue/probe.svg', ?, ?, ?, 'COMMON', 'MARSH', 'PACK')
						""")) {
			statement.setObject(1, UUID.randomUUID());
			statement.setString(2, name);
			statement.setInt(3, force);
			statement.setInt(4, cunning);
			statement.setInt(5, empathy);
			statement.executeUpdate();
		}
	}

	private void insertOwnedWithUnknownSpecies(UUID playerId, UUID speciesId) throws SQLException {
		try (Connection connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(), RUNTIME_USER, RUNTIME_PASSWORD);
				PreparedStatement statement = connection.prepareStatement("""
						INSERT INTO collection_service.owned_monster (id, player_id, species_id, bond, obtained_source)
						VALUES (?, ?, ?, 1, 'STARTER')
						""")) {
			statement.setObject(1, UUID.randomUUID());
			statement.setObject(2, playerId);
			statement.setObject(3, speciesId);
			statement.executeUpdate();
		}
	}

	private void insertDuplicateTeamMember(Team team, OwnedMonster monster, int position) throws SQLException {
		insertTeamMember(team.getId(), monster.getId(), team.getPlayerId(), position);
	}

	private void insertTeamMember(UUID teamId, UUID ownedMonsterId, UUID playerId, int position) throws SQLException {
		try (Connection connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(), RUNTIME_USER, RUNTIME_PASSWORD);
				PreparedStatement statement = connection.prepareStatement("""
						INSERT INTO collection_service.team_member (team_id, owned_monster_id, player_id, position)
						VALUES (?, ?, ?, ?)
						""")) {
			statement.setObject(1, teamId);
			statement.setObject(2, ownedMonsterId);
			statement.setObject(3, playerId);
			statement.setInt(4, position);
			statement.executeUpdate();
		}
	}

}
