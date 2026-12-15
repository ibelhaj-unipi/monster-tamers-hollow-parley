package it.unipi.monstertamers.collectionservice.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.jwt.Jwt;

import it.unipi.monstertamers.collectionservice.api.ApiErrorWriter;

class RequestSecurityTests {
	@Test
	void boundsUnannouncedBodiesAndPreservesBytesAtLimit() throws Exception {
		var filter = new RequestSizeFilter(new ApiErrorWriter());
		for (int size : List.of(16384, 16385)) {
			var request = new MockHttpServletRequest("POST", "/api/v1/teams") {
				@Override public long getContentLengthLong() { return -1; }
			};
			request.setContent("x".repeat(size).getBytes(java.nio.charset.StandardCharsets.UTF_8));
			var response = new MockHttpServletResponse();
			filter.doFilter(request, response, (req, res) -> {
				assertThat(size).isEqualTo(16384);
				assertThat(req.getInputStream().readAllBytes()).isEqualTo(request.getContentAsByteArray());
			});
			assertThat(response.getStatus()).isEqualTo(size > 16384 ? 413 : 200);
		}
	}

	@Test
	void rolesAreSeparateFromScopesAndLimitedToRealmAndCollection() {
		var token = Jwt.withTokenValue("fixture").header("alg", "RS256")
				.claim("scope", "openid collection:capture:read")
				.claim("realm_access", Map.of("roles", List.of("player", "collection:capture:write")))
				.claim("resource_access", Map.of("collection", Map.of("roles", List.of("viewer")),
						"other", Map.of("roles", List.of("admin")))).build();
		assertThat(SecurityConfiguration.authorities(token, "collection")).extracting(a -> a.getAuthority())
				.containsExactlyInAnyOrder("SCOPE_openid", "SCOPE_collection:capture:read",
						"ROLE_player", "ROLE_collection:capture:write", "ROLE_viewer");
	}
}
