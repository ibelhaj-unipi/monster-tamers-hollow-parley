package it.unipi.monstertamers.collectionservice.collection;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

import it.unipi.monstertamers.collectionservice.security.PlayerIdentityResolver;

@RestController
@RequestMapping("/api/v1/collection")
public class PersonalCollectionController {
	private final PlayerIdentityResolver identities;
	private final PersonalCollectionService collection;

	public PersonalCollectionController(PlayerIdentityResolver identities, PersonalCollectionService collection) {
		this.identities = identities;
		this.collection = collection;
	}

	@GetMapping
	public PersonalCollectionDtos.CollectionView list(@AuthenticationPrincipal Jwt caller) {
		return collection.list(identities.resolve(caller));
	}

	@GetMapping("/{monsterId}")
	public PersonalCollectionDtos.MonsterView get(@AuthenticationPrincipal Jwt caller,
			@PathVariable UUID monsterId) {
		return collection.get(identities.resolve(caller), monsterId);
	}

	@PatchMapping("/{monsterId}")
	public PersonalCollectionDtos.MonsterView changeNickname(@AuthenticationPrincipal Jwt caller,
			@PathVariable UUID monsterId, @RequestBody JsonNode body) {
		if (body == null || !body.isObject() || body.size() != 1
				|| body.properties().stream().noneMatch(property -> property.getKey().equals("nickname"))) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only the nickname field may be changed");
		}
		JsonNode value = body.get("nickname");
		if (!value.isNull() && !value.isString()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nickname must be a string or null");
		}
		String nickname = value.isNull() ? null : NicknamePolicy.sanitize(value.stringValue());
		return collection.changeNickname(identities.resolve(caller), monsterId, nickname);
	}
}
