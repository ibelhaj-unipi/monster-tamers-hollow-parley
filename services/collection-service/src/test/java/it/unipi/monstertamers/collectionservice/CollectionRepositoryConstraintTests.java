package it.unipi.monstertamers.collectionservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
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

@SpringBootTest
@Testcontainers
class CollectionRepositoryConstraintTests {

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

	@DynamicPropertySource
	static void configureRuntime(DynamicPropertyRegistry registry) {
		registry.add("COLLECTION_OIDC_ISSUER", () -> "https://identity.example.test/collection-service-test");
		registry.add("COLLECTION_OIDC_JWK_SET_URI", () -> "https://identity.example.test/jwks");
		registry.add("COLLECTION_OIDC_AUDIENCE", () -> "collection-service-test");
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
	void rejectsDuplicateMonsterOrPositionInOneTeamAndMissingForeignKeys() {
		OwnedMonster first = saveOwned(owned(UUID.randomUUID(), mossgrum(), null));
		OwnedMonster second = saveOwned(owned(first.getPlayerId(), quillwick(), null));
		Team team = saveTeam(new Team(UUID.randomUUID(), first.getPlayerId(), "First draft",
				OffsetDateTime.now(), OffsetDateTime.now()));
		saveMember(new TeamMember(team, first, 1));

		assertThatThrownBy(() -> insertDuplicateTeamMember(team, first, 2)).isInstanceOf(SQLException.class);
		assertThatThrownBy(() -> saveMember(new TeamMember(team, second, 1)))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> saveMember(new TeamMember(team, second, 4)))
				.isInstanceOf(DataIntegrityViolationException.class);

		OwnedMonster foreignOwner = saveOwned(owned(UUID.randomUUID(), dunekit(), null));
		assertThatThrownBy(() -> saveMember(new TeamMember(team, foreignOwner, 2)))
				.isInstanceOf(DataIntegrityViolationException.class);

		assertThatThrownBy(() -> insertTeamMember(UUID.randomUUID(), second.getId(), team.getPlayerId(), 2))
				.isInstanceOf(SQLException.class);
		assertThatThrownBy(() -> insertTeamMember(team.getId(), UUID.randomUUID(), team.getPlayerId(), 2))
				.isInstanceOf(SQLException.class);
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
