package it.unipi.monstertamers.playerservice.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.security.authorization.AuthorizationDecision;
import it.unipi.monstertamers.playerservice.reward.RewardSettings;
import it.unipi.monstertamers.playerservice.reward.RewardAuthorization;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableConfigurationProperties(RewardSettings.class)
public class SecurityConfiguration {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, RewardSettings settings,
            @org.springframework.beans.factory.annotation.Value("${PLAYER_OIDC_AUDIENCE:}") String publicAudience) throws Exception {
        var authenticationConverter = new JwtAuthenticationConverter();
        var timestamps = new RequiredJwtTimestampValidator();
        var rewardAuthorization = new RewardAuthorization(settings, publicAudience);
        return http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/internal/**").access((authentication, context) -> new AuthorizationDecision(
                                rewardAuthorization.internal(authentication.get(), context.getRequest())))
                        .anyRequest().access((authentication, context) -> new AuthorizationDecision(
                                rewardAuthorization.publicApi(authentication.get()))))
                .oauth2ResourceServer(resourceServer -> resourceServer.jwt(jwt -> jwt.jwtAuthenticationConverter(token -> {
                    if (timestamps.validate(token).hasErrors()) {
                        throw new InvalidBearerTokenException("JWT timestamp claims are invalid");
                    }
                    if (token.getSubject() == null || token.getSubject().isBlank()) {
                        throw new InvalidBearerTokenException("A nonblank subject claim is required");
                    }
                    return authenticationConverter.convert(token);
                })))
                .build();
    }
}
