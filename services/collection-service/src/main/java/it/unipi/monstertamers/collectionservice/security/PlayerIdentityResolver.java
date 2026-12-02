package it.unipi.monstertamers.collectionservice.security;

import java.util.UUID;

import org.springframework.security.oauth2.jwt.Jwt;

/** Resolves validated caller claims through Player's authenticated self-profile API. */
public interface PlayerIdentityResolver {
	UUID resolve(Jwt caller);
}
