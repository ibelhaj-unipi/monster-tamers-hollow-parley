package it.unipi.monstertamers.collectionservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import it.unipi.monstertamers.collectionservice.collection.TeamValidator;
import it.unipi.monstertamers.collectionservice.config.TeamLimits;

class TeamValidatorTests {
	private static final UUID MONSTER_ONE = UUID.fromString("40000000-0000-4000-8000-000000000001");
	private static final UUID MONSTER_TWO = UUID.fromString("40000000-0000-4000-8000-000000000002");
	private static final UUID MONSTER_THREE = UUID.fromString("40000000-0000-4000-8000-000000000003");
	private static final UUID MONSTER_FOUR = UUID.fromString("40000000-0000-4000-8000-000000000004");
	private final TeamValidator validator = new TeamValidator(new TeamLimits(5, 3, 80,
			"^[\\p{L}\\p{N}][\\p{L}\\p{N} _'-]*$"));

	@Test
	void trimsValidNamesAndAcceptsAValidTeam() {
		assertThat(validator.validateName("  Moon Guard  ")).isEqualTo("Moon Guard");
		assertThat(validator.validateMonsterIds(List.of(MONSTER_ONE, MONSTER_TWO))).containsExactly(MONSTER_ONE, MONSTER_TWO);
	}

	@Test
	void rejectsEmptyAndOversizedTeams() {
		assertBadRequest(() -> validator.validateMonsterIds(List.of()));
		assertBadRequest(() -> validator.validateMonsterIds(List.of(MONSTER_ONE, MONSTER_TWO, MONSTER_THREE, MONSTER_FOUR)));
	}

	@Test
	void rejectsDuplicateMonsterIds() {
		assertBadRequest(() -> validator.validateMonsterIds(List.of(MONSTER_ONE, MONSTER_ONE)));
	}

	@Test
	void appliesTheConfiguredMaximumAndNameRules() {
		TeamValidator smallerLimit = new TeamValidator(new TeamLimits(5, 1, 6, "^[A-Z][A-Z ]*$"));
		assertThat(smallerLimit.validateMonsterIds(List.of(MONSTER_ONE))).containsExactly(MONSTER_ONE);
		assertBadRequest(() -> smallerLimit.validateMonsterIds(List.of(MONSTER_ONE, MONSTER_TWO)));
		assertThat(smallerLimit.validateName("TEAM")).isEqualTo("TEAM");
		assertBadRequest(() -> smallerLimit.validateName("team"));
		assertBadRequest(() -> smallerLimit.validateName("TOO LONG"));
	}

	private static void assertBadRequest(org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
		assertThatThrownBy(action).isInstanceOf(ResponseStatusException.class)
				.isInstanceOfSatisfying(ResponseStatusException.class,
						exception -> assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
	}
}
