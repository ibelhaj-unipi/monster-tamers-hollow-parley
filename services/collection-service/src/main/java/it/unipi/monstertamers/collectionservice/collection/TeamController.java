package it.unipi.monstertamers.collectionservice.collection;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import it.unipi.monstertamers.collectionservice.security.PlayerIdentityResolver;

@RestController
@RequestMapping("/api/v1/team")
public class TeamController {
    private final PlayerIdentityResolver identities;
    private final TeamService teams;

    public TeamController(PlayerIdentityResolver identities, TeamService teams) {
        this.identities = identities;
        this.teams = teams;
    }

    @GetMapping
    public TeamDtos.TeamView get(@AuthenticationPrincipal Jwt caller) {
        return teams.get(identities.resolve(caller));
    }

    @PutMapping
    public TeamDtos.TeamView save(@AuthenticationPrincipal Jwt caller, @RequestBody TeamDtos.SaveTeamRequest request) {
        return teams.save(identities.resolve(caller), request);
    }
}
