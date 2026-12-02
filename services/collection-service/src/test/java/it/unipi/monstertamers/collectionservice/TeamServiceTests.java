package it.unipi.monstertamers.collectionservice;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import it.unipi.monstertamers.collectionservice.collection.TeamDtos;
import it.unipi.monstertamers.collectionservice.collection.TeamService;
import it.unipi.monstertamers.collectionservice.persistence.OwnedMonsterRepository;
import it.unipi.monstertamers.collectionservice.persistence.TeamMemberRepository;
import it.unipi.monstertamers.collectionservice.persistence.TeamRepository;

@ExtendWith(MockitoExtension.class)
class TeamServiceTests {
    @Mock TeamRepository teams;
    @Mock TeamMemberRepository members;
    @Mock OwnedMonsterRepository monsters;
    @InjectMocks TeamService service;

    @Test void savesEmptyDraftAsInvalidTeam() {
        UUID player = UUID.randomUUID();
        when(teams.findByPlayerId(player)).thenReturn(Optional.empty());
        var response = service.save(player, new TeamDtos.SaveTeamRequest(0L, List.of()));
        assertFalse(response.valid());
        assertEquals(List.of("TEAM_EMPTY"), response.validationCodes());
    }

    @Test void rejectsDuplicateSpeciesIds() {
        UUID player = UUID.randomUUID(), species = UUID.randomUUID();
        assertThrows(ResponseStatusException.class, () -> service.save(player,
                new TeamDtos.SaveTeamRequest(0L, List.of(species, species))));
        verifyNoInteractions(teams, members, monsters);
    }

    @Test void rejectsSpeciesNotOwnedByCaller() {
        UUID player = UUID.randomUUID(), species = UUID.randomUUID();
        when(teams.findByPlayerId(player)).thenReturn(Optional.empty());
        when(monsters.findByPlayerIdAndSpeciesId(player, species)).thenReturn(Optional.empty());
        assertThrows(ResponseStatusException.class, () -> service.save(player,
                new TeamDtos.SaveTeamRequest(0L, List.of(species))));
    }
}
