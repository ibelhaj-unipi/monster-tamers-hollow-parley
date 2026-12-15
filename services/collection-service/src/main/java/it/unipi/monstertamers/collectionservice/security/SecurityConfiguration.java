package it.unipi.monstertamers.collectionservice.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationManagers;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

import java.time.Clock;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;

import it.unipi.monstertamers.collectionservice.api.ApiErrorWriter;

@Configuration
public class SecurityConfiguration {
	private static final Duration JWT_CLOCK_SKEW = Duration.ofSeconds(30);

	@Bean
	Clock collectionClock() {
		return Clock.systemUTC();
	}

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, ApiErrorWriter errors,
			@Value("${spring.security.oauth2.resourceserver.jwt.audiences}") String publicAudience,
			@Value("${collection.security.internal-audience:}") String internalAudience,
			@Value("${collection.security.starter-enabled:false}") boolean starterEnabled,
			@Value("${collection.security.starter-caller-azp:}") String expectedAzp,
			@Value("${collection.security.starter-caller-sub:}") String expectedSubject,
			@Value("${collection.security.receipt-caller-azp:}") String receiptAzp,
			@Value("${collection.security.receipt-caller-sub:}") String receiptSubject,
			@Value("${collection.security.team-snapshot-caller-azp:}") String snapshotCallerAzp,
			@Value("${collection.security.team-snapshot-caller-sub:}") String snapshotCallerSubject) throws Exception {
		var authenticationConverter = new JwtAuthenticationConverter();
		authenticationConverter.setJwtGrantedAuthoritiesConverter(token -> authorities(token, publicAudience));
		AuthorizationManager<RequestAuthorizationContext> browser = (authentication, context) ->
				new AuthorizationDecision(authentication.get() instanceof JwtAuthenticationToken caller
						&& (internalAudience.isBlank() || caller.getToken().getAudience() == null
								|| !caller.getToken().getAudience().contains(internalAudience)));
		var snapshotAccess = serviceAccess(publicAudience, internalAudience, snapshotCallerAzp,
				snapshotCallerSubject, "collection:team-snapshot:read");
		AuthenticationEntryPoint apiAuthenticationEntryPoint = (request, response, exception) -> errors.write(request,
				response, org.springframework.http.HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Authentication required.");
		return http
				.csrf(csrf -> csrf.disable())
				.requestCache(cache -> cache.disable())
				.addFilterAfter(new RequestSizeFilter(errors), AuthorizationFilter.class)
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.authorizeHttpRequests(authorize -> authorize
						.requestMatchers(HttpMethod.GET, "/api/v1/health").permitAll()
						.requestMatchers(HttpMethod.GET, "/api/v1/species", "/api/v1/species/*",
								"/api/v1/species/*/image", "/api/v1/collection", "/api/v1/collection/*",
								"/api/v1/teams", "/api/v1/teams/*").access(browser)
						.requestMatchers(HttpMethod.PATCH, "/api/v1/collection/*").access(browser)
						.requestMatchers(HttpMethod.POST, "/api/v1/teams").access(browser)
						.requestMatchers(HttpMethod.PUT, "/api/v1/teams/*").access(browser)
						.requestMatchers(HttpMethod.DELETE, "/api/v1/teams/*").access(browser)
						.requestMatchers(HttpMethod.PUT, "/internal/v1/players/*/starter-grant")
						.access((authentication, context) -> {
							var authenticated = authentication.get();
							if (!(authenticated instanceof JwtAuthenticationToken jwtAuthentication)) {
								return new AuthorizationDecision(false);
							}
							Jwt token = jwtAuthentication.getToken();
							var audiences = token.getAudience();
							boolean allowed = starterEnabled && context.getRequest().isSecure()
									&& !publicAudience.isBlank()
									&& !internalAudience.isBlank()
									&& !internalAudience.equals(publicAudience)
									&& !expectedAzp.isBlank() && !expectedSubject.isBlank()
									&& audiences != null && audiences.contains(publicAudience)
									&& audiences.contains(internalAudience)
									&& expectedAzp.equals(token.getClaimAsString("azp"))
									&& expectedSubject.equals(token.getSubject())
									&& hasExactStarterScope(token)
									&& jwtAuthentication.getAuthorities().stream()
										.anyMatch(authority -> authority.getAuthority().equals("SCOPE_collection:starter-grant:write"));
							return new AuthorizationDecision(allowed);
						})
						.requestMatchers(HttpMethod.POST, "/internal/v1/team-snapshots")
						.access(snapshotAccess)
						.requestMatchers(HttpMethod.GET, "/internal/players/*/teams/*/snapshot")
						.access(snapshotAccess)
						.requestMatchers(HttpMethod.POST, "/internal/players/*/monsters/grant")
						.access(serviceAccess(publicAudience, internalAudience, snapshotCallerAzp,
								snapshotCallerSubject, "collection:monster-grant:write"))
						.requestMatchers(HttpMethod.PUT, "/internal/v1/encounter-captures/*")
						.access(serviceAccess(publicAudience, internalAudience, snapshotCallerAzp,
								snapshotCallerSubject, "collection:capture:write"))
						.requestMatchers(HttpMethod.GET, "/internal/v1/encounter-captures/*")
						.access(AuthorizationManagers.anyOf(
								serviceAccess(publicAudience, internalAudience, snapshotCallerAzp,
										snapshotCallerSubject, "collection:capture:read"),
								serviceAccess(publicAudience, internalAudience, receiptAzp,
										receiptSubject, "collection:capture:read")))
						.anyRequest().denyAll())
				.exceptionHandling(exceptions -> exceptions
						.authenticationEntryPoint(apiAuthenticationEntryPoint)
						.accessDeniedHandler((request, response, exception) -> errors.write(request, response,
								org.springframework.http.HttpStatus.FORBIDDEN, "FORBIDDEN", "This operation is not available.")))
				.oauth2ResourceServer(resourceServer -> resourceServer
						.authenticationEntryPoint(apiAuthenticationEntryPoint)
						.jwt(jwt -> jwt.jwtAuthenticationConverter(token -> {
							if (token.getSubject() == null || token.getSubject().isBlank()) {
								throw new InvalidBearerTokenException("A nonblank subject claim is required");
							}
							return authenticationConverter.convert(token);
						})))
				.build();
	}

	static Collection<GrantedAuthority> authorities(Jwt token, String audience) {
		var authorities = new LinkedHashSet<>(new JwtGrantedAuthoritiesConverter().convert(token));
		addRoles(authorities, token.getClaim("realm_access"));
		if (token.getClaims().get("resource_access") instanceof Map<?, ?> clients) {
			addRoles(authorities, clients.get(audience));
		}
		return authorities;
	}

	private static void addRoles(Collection<GrantedAuthority> authorities, Object access) {
		if (access instanceof Map<?, ?> map && map.get("roles") instanceof Collection<?> roles) {
			for (Object role : roles) {
				if (role instanceof String name && name.matches("[a-zA-Z0-9._:-]{1,128}")) {
					authorities.add(new SimpleGrantedAuthority("ROLE_" + name));
				}
			}
		}
	}

	private static AuthorizationManager<RequestAuthorizationContext> serviceAccess(
			String publicAudience, String internalAudience, String azp, String subject, String scope) {
		return (authentication, context) -> {
			if (!(authentication.get() instanceof JwtAuthenticationToken caller)) {
				return new AuthorizationDecision(false);
			}
			Jwt token = caller.getToken();
			var audiences = token.getAudience();
			return new AuthorizationDecision(context.getRequest().isSecure()
					&& !publicAudience.isBlank() && !internalAudience.isBlank()
					&& !internalAudience.equals(publicAudience)
					&& audiences != null && audiences.contains(publicAudience) && audiences.contains(internalAudience)
					&& !azp.isBlank() && azp.equals(token.getClaimAsString("azp"))
					&& !subject.isBlank() && subject.equals(token.getSubject())
					&& caller.getAuthorities().stream().anyMatch(a -> ("SCOPE_" + scope).equals(a.getAuthority())));
		};
	}

	static boolean hasExactStarterScope(Jwt token) {
		Object scope = token.getClaims().get("scope");
		if (scope == null) scope = token.getClaims().get("scp");
		if (scope instanceof String scopeText) {
			String trimmed = scopeText.trim();
			return trimmed.equals("collection:starter-grant:write");
		}
		if (scope instanceof Collection<?> scopes) {
			return scopes.size() == 1 && scopes.contains("collection:starter-grant:write");
		}
		return false;
	}

	@Bean
	JwtDecoder collectionJwtDecoder(
			@Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}") String jwkSetUri,
			@Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
			@Value("${spring.security.oauth2.resourceserver.jwt.audiences}") String audience,
			@Value("${collection.security.starter-enabled:false}") boolean starterEnabled,
			@Value("${collection.security.jwks-certificate-sha256:}") String jwksPins,
			Clock clock) {
		var https = PinnedPlayerRestClientConfiguration.jwksRestTemplate(URI.create(jwkSetUri), jwksPins, starterEnabled);
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).restOperations(https).build();
		decoder.setJwtValidator(tokenValidator(issuer, audience, clock));
		return decoder;
	}

	public static OAuth2TokenValidator<Jwt> tokenValidator(String issuer, String audience, Clock clock) {
		OAuth2TokenValidator<Jwt> audienceValidator = token -> !audience.isBlank()
				&& token.getAudience() != null && token.getAudience().contains(audience)
				? OAuth2TokenValidatorResult.success()
				: failure("Required audience is missing");
		return new DelegatingOAuth2TokenValidator<>(new JwtIssuerValidator(issuer),
			timestampValidator(clock, JWT_CLOCK_SKEW), audienceValidator);
	}

	static OAuth2TokenValidator<Jwt> timestampValidator(Clock clock, Duration allowedClockSkew) {
		JwtTimestampValidator timestampValidator = new JwtTimestampValidator(allowedClockSkew);
		timestampValidator.setClock(clock);
		return new DelegatingOAuth2TokenValidator<>(timestampValidator, issuedAtValidator(clock, allowedClockSkew));
	}

	static OAuth2TokenValidator<Jwt> issuedAtValidator(Clock clock, Duration allowedClockSkew) {
		return token -> {
			Instant issuedAt = token.getIssuedAt();
			Instant expiresAt = token.getExpiresAt();
			Instant now = clock.instant();
			if (issuedAt == null || expiresAt == null || issuedAt.isAfter(now.plus(allowedClockSkew))
					|| !expiresAt.isAfter(issuedAt)) {
				return failure("Token must have a valid issued-at and expiration time");
			}
			return OAuth2TokenValidatorResult.success();
		};
	}

	private static OAuth2TokenValidatorResult failure(String description) {
		return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", description, null));
	}
}
