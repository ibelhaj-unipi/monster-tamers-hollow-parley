package it.unipi.monstertamers.collectionservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import it.unipi.monstertamers.collectionservice.collection.AdmissionSnapshotService;
import it.unipi.monstertamers.collectionservice.collection.CaptureSettlementService;
import it.unipi.monstertamers.collectionservice.collection.TeamService;
import it.unipi.monstertamers.collectionservice.persistence.OwnedMonsterRepository;
import tools.jackson.databind.json.JsonMapper;

class EncounterEffectsTests extends CollectionDatabaseTest {
	private static final String SNAPSHOT = "/internal/v1/team-snapshots";
	private static final String CAPTURE = "/internal/v1/encounter-captures/{id}";
	private static final String WRITE = "collection:capture:write";
	private static final String READ = "collection:capture:read";
	private static final UUID SPECIES = UUID.fromString("10000000-0000-4000-8000-000000000003");
	private static final String POLICY = "4d70d8e1170ff9ea387e28a5bbaff52a437f39ff863455e2f641da72f22e6515";
	private static final JsonMapper JSON = JsonMapper.builder().build();

	@Autowired MockMvc mvc;
	@Autowired TeamService teams;
	@Autowired OwnedMonsterRepository monsters;
	@Autowired JdbcTemplate jdbc;
	@Autowired TransactionTemplate transactions;
	@Autowired CaptureSettlementService settlements;

	private final UUID player = UUID.randomUUID();

	private String command(UUID id, int seq, String outcome) {
		return JSON.writeValueAsString(new CaptureSettlementService.Command(player, id, Integer.toString(seq),
				"a".repeat(64), "v1.0", POLICY, outcome, 1, SPECIES));
	}

	private ResultActions settle(UUID id, String body) throws Exception {
		return mvc.perform(put(CAPTURE, id).secure(true).header("Authorization", issuer.acting(WRITE, player))
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions admit(UUID id, UUID team, long version) throws Exception {
		String body = """
				{"playerId":"%s","encounterId":"%s","teamId":"%s","expectedTeamVersion":"%d","rulesVersion":"v1.0"}
				""".formatted(player, id, team, version);
		return mvc.perform(post(SNAPSHOT).secure(true).header("Authorization", issuer.acting(EncounterTestIssuer.READ, player))
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private String playerToken() throws Exception {
		return issuer.bearer("player-service-test", "service-account-player-test", EncounterTestIssuer.AUDIENCES, READ);
	}

	@Test
	void admissionRequiresASignedPlayerBindingAndAnOwnedTeam() throws Exception {
		UUID first = UUID.randomUUID();
		settle(first, command(first, 1, "ACCORD")).andExpect(status().isCreated());
		var monster = monsters.findAllByPlayerIdOrderByObtainedAtAsc(player).getFirst();
		var team = teams.create(player, "My team", List.of(monster.getId()));
		UUID other = UUID.randomUUID();
		String body = """
				{"playerId":"%s","encounterId":"%s","teamId":"%s","expectedTeamVersion":"0","rulesVersion":"v1.0"}
				""".formatted(player, UUID.randomUUID(), team.teamId());
		String foreign = issuer.acting(EncounterTestIssuer.READ, other);
		for (String token : List.of(issuer.encounter(EncounterTestIssuer.READ), foreign)) {
			mvc.perform(post(SNAPSHOT).secure(true).header("Authorization", token)
					.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
		}
		mvc.perform(post(SNAPSHOT).secure(true).header("Authorization", foreign)
				.contentType(MediaType.APPLICATION_JSON).content(body.replace(player.toString(), other.toString())))
				.andExpect(status().isNotFound());
	}

	@Test
	void snapshotStaysFrozenAcrossConcurrentAdmissionBondGrowthTeamDeletionAndRestart() throws Exception {
		UUID first = UUID.randomUUID();
		String receipt = settle(first, command(first, 1, "ACCORD")).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		var monster = monsters.findAllByPlayerIdOrderByObtainedAtAsc(player).getFirst();
		var team = teams.create(player, "My team", List.of(monster.getId()));
		UUID id = UUID.randomUUID();
		admit(id, team.teamId(), team.teamVersion() + 1).andExpect(status().isConflict());
		admit(id, UUID.randomUUID(), 0).andExpect(status().isNotFound());
		String original = concurrent(() -> admit(id, team.teamId(), team.teamVersion()).andReturn().getResponse());
		var snapshot = JSON.readTree(original);
		assertThat(snapshot.path("snapshotId").isString()).isTrue();
		assertThat(snapshot.path("collectionAppliedResultSeq").stringValue()).isEqualTo("1");
		assertThat(snapshot.path("teamVersion").stringValue()).isEqualTo("0");
		assertThat(snapshot.path("contentVersion").stringValue()).isEqualTo("v1.0");
		var member = snapshot.path("members").get(0);
		assertThat(member.path("trait").stringValue()).isEqualTo("SWAY_FORCE");
		assertThat(member.path("entryVersion").stringValue()).isEqualTo("0");
		assertThat(member.path("bond").intValue()).isEqualTo(1);

		UUID next = UUID.randomUUID();
		settle(next, command(next, 2, "ACCORD")).andExpect(status().isCreated());
		admit(UUID.randomUUID(), team.teamId(), 0).andExpect(jsonPath("$.members[0].bond").value(2))
				.andExpect(jsonPath("$.collectionAppliedResultSeq").value("2"));
		teams.delete(player, team.teamId());
		admit(id, team.teamId(), 0).andExpect(status().isOk()).andExpect(content().string(original));
		admit(id, UUID.randomUUID(), 0).andExpect(status().isConflict());

		// Recreate the application with a fresh connection pool and changed policy over the same database.
		try (var context = new SpringApplicationBuilder(CollectionServiceApplication.class).run(
				"--server.address=127.0.0.1", "--server.port=0", "--server.ssl.enabled=false",
				"--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
				"--spring.datasource.username=" + RUNTIME_USER, "--spring.datasource.password=" + RUNTIME_PASSWORD,
				"--COLLECTION_OIDC_ISSUER=" + EncounterTestIssuer.ISSUER,
				"--COLLECTION_OIDC_JWK_SET_URI=" + issuer.jwksUri(), "--COLLECTION_JWKS_TLS_CERTIFICATE_SHA256=" + issuer.pin(),
				"--COLLECTION_OIDC_AUDIENCE=collection-service-test", "--collection.encounter.content-version=v2",
				"--collection.encounter.rules-version=v2", "--collection.encounter.policy-digest=" + "b".repeat(64))) {
			var replay = context.getBean(AdmissionSnapshotService.class).admit(player, team.teamId(), id, 0, "v1.0");
			assertThat(replay.created()).isFalse();
			assertThat(JSON.writeValueAsString(replay.snapshot())).isEqualTo(original);
			var service = context.getBean(CaptureSettlementService.class);
			assertThat(service.receipt(first)).isEqualTo(JSON.readTree(receipt));
			var result = service.settle(JSON.readValue(command(first, 1, "ACCORD"), CaptureSettlementService.Command.class));
			assertThat(result.path("created").booleanValue()).isFalse();
			assertThat(result.path("receipt")).isEqualTo(JSON.readTree(receipt));
		}
	}

	@Test
	void capturesApplyInSequenceAndOnlyAnAlreadyMaxedBondEarnsFive() throws Exception {
		UUID first = UUID.randomUUID();
		String body = command(first, 1, "FLAWLESS_ACCORD");
		String receipt = concurrent(() -> settle(first, body).andReturn().getResponse());
		assertThat(JSON.readTree(receipt).path("decision").stringValue()).isEqualTo("NEW_SPECIES");
		for (int seq = 2; seq <= 4; seq++) {
			UUID id = UUID.randomUUID();
			settle(id, command(id, seq, "ACCORD")).andExpect(status().isCreated())
					.andExpect(jsonPath("$.decision").value("DUPLICATE_BOND_INCREASE"))
					.andExpect(jsonPath("$.bondAfter").value(seq));
		}
		UUID sixth = UUID.randomUUID();
		settle(sixth, command(sixth, 6, "ACCORD")).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("SEQUENCE_GAP")).andExpect(jsonPath("$.retryable").value(true));
		UUID fifth = UUID.randomUUID();
		settle(fifth, command(fifth, 5, "ACCORD")).andExpect(status().isCreated())
				.andExpect(jsonPath("$.bondBefore").value(4)).andExpect(jsonPath("$.bondAfter").value(5))
				.andExpect(jsonPath("$.bonusEntitlement.standingAmount").value("0"));
		settle(sixth, command(sixth, 6, "ACCORD")).andExpect(status().isCreated())
				.andExpect(jsonPath("$.decision").value("MAX_BOND_DUPLICATE"))
				.andExpect(jsonPath("$.bondBefore").value(5)).andExpect(jsonPath("$.bondAfter").value(5))
				.andExpect(jsonPath("$.bonusEntitlement.kind").value("MAX_BOND_DUPLICATE"))
				.andExpect(jsonPath("$.bonusEntitlement.standingAmount").value("5"));
		int seq = 7;
		for (String outcome : List.of("TRUCE", "REBUFF")) {
			UUID id = UUID.randomUUID();
			settle(id, command(id, seq++, outcome)).andExpect(status().isCreated())
					.andExpect(jsonPath("$.decision").value("NO_CAPTURE"))
					.andExpect(jsonPath("$.bondBefore").value(org.hamcrest.Matchers.nullValue()))
					.andExpect(jsonPath("$.bondAfter").value(org.hamcrest.Matchers.nullValue()))
					.andExpect(jsonPath("$.bonusEntitlement.standingAmount").value("0"));
		}
		settle(first, body).andExpect(status().isOk()).andExpect(content().string(receipt));
		settle(first, command(first, 1, "TRUCE")).andExpect(status().isConflict())
				.andExpect(jsonPath("$.retryable").value(false));
		UUID stale = UUID.randomUUID();
		settle(stale, command(stale, 2, "ACCORD")).andExpect(status().isConflict());
		mvc.perform(get(CAPTURE, first).secure(true).header("Authorization", playerToken()))
				.andExpect(status().isOk()).andExpect(content().string(receipt));
		assertThat(monsters.findAllByPlayerIdOrderByObtainedAtAsc(player)).singleElement().satisfies(m -> {
			assertThat(m.getBond()).isEqualTo(5);
			assertThat(m.getEntryVersion()).isEqualTo(4);
		});
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM collection_service.capture_receipt
				JOIN collection_service.capture_outbox USING (receipt_id) WHERE player_id = ?
				""", Integer.class, player)).isEqualTo(8);
	}

	@Test
	void invalidCommandsAndUnauthorizedCallersCannotCreateOrReadReceipts() throws Exception {
		UUID id = UUID.randomUUID();
		String body = command(id, 1, "ACCORD");
		for (String token : List.of(issuer.encounter(WRITE), issuer.acting(WRITE, UUID.randomUUID()), playerToken(),
				issuer.bearer("browser", player.toString(), EncounterTestIssuer.AUDIENCES, WRITE))) {
			mvc.perform(put(CAPTURE, id).secure(true).header("Authorization", token)
					.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
		}
		settle(UUID.randomUUID(), body).andExpect(status().isBadRequest());
		settle(id, body.replace("{", "{\"bondAfter\":5,")).andExpect(status().isBadRequest());
		settle(id, body.replace(POLICY, "c".repeat(64))).andExpect(status().isConflict());
		settle(id, body.replace(SPECIES.toString(), UUID.randomUUID().toString()))
				.andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("UNKNOWN_SPECIES"));
		mvc.perform(get(CAPTURE, id).secure(true).header("Authorization", issuer.encounter(READ)))
				.andExpect(status().isForbidden());
		mvc.perform(get(CAPTURE, id).secure(true).header("Authorization", playerToken())).andExpect(status().isNotFound());
		settle(id, body).andExpect(status().isCreated());
		UUID conflicting = UUID.randomUUID();
		settle(conflicting, command(conflicting, 1, "ACCORD")).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("KEY_CONFLICT"));
		mvc.perform(get(CAPTURE, id).secure(true).header("Authorization", issuer.acting(READ, UUID.randomUUID())))
				.andExpect(status().isForbidden());
		mvc.perform(get(CAPTURE, id).secure(true).header("Authorization", issuer.acting(READ, player)))
				.andExpect(status().isOk());
		mvc.perform(get(CAPTURE, id).secure(true).header("Authorization", issuer.acting(WRITE, player)))
				.andExpect(status().isForbidden());
	}

	@Test
	void transactionRollbackLeavesNoMonsterReceiptOrSequenceAdvance() throws Exception {
		UUID id = UUID.randomUUID();
		String body = command(id, 1, "ACCORD");
		transactions.executeWithoutResult(status -> {
			var result = settlements.settle(JSON.readValue(body, CaptureSettlementService.Command.class));
			assertThat(result.path("created").booleanValue()).isTrue();
			status.setRollbackOnly();
		});
		assertThat(monsters.findAllByPlayerIdOrderByObtainedAtAsc(player)).isEmpty();
		mvc.perform(get(CAPTURE, id).secure(true).header("Authorization", playerToken())).andExpect(status().isNotFound());
		settle(id, body).andExpect(status().isCreated());
	}

	private String concurrent(Callable<MockHttpServletResponse> request) throws Exception {
		var start = new CyclicBarrier(2);
		Callable<MockHttpServletResponse> submit = () -> { start.await(10, TimeUnit.SECONDS); return request.call(); };
		try (var pool = Executors.newFixedThreadPool(2)) {
			var a = pool.submit(submit);
			var b = pool.submit(submit);
			var first = a.get(20, TimeUnit.SECONDS);
			var second = b.get(20, TimeUnit.SECONDS);
			assertThat(List.of(first.getStatus(), second.getStatus())).containsExactlyInAnyOrder(201, 200);
			assertThat(first.getContentAsString()).isEqualTo(second.getContentAsString());
			return first.getContentAsString();
		}
	}
}
