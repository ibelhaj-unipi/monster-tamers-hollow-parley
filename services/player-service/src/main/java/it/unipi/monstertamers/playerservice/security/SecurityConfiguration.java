package it.unipi.monstertamers.playerservice.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import it.unipi.monstertamers.playerservice.onboarding.OnboardingAuthorization;
import it.unipi.monstertamers.playerservice.onboarding.OnboardingCorrelation;
import it.unipi.monstertamers.playerservice.onboarding.OnboardingErrors;
import it.unipi.monstertamers.playerservice.onboarding.OnboardingSettings;
import it.unipi.monstertamers.playerservice.reward.RewardSettings;
import it.unipi.monstertamers.playerservice.reward.RewardAuthorization;

@Configuration
@EnableConfigurationProperties({OnboardingSettings.class, RewardSettings.class})
public class SecurityConfiguration {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
            OnboardingSettings settings, RewardSettings rewardSettings, @Value("${PLAYER_OIDC_AUDIENCE}") String audience) throws Exception {
        var authenticationConverter = new JwtAuthenticationConverter();
        var onboarding = new OnboardingAuthorization(settings,audience);
        var rewards = new RewardAuthorization(rewardSettings,audience);
        return http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(new OnboardingCorrelation(), BearerTokenAuthenticationFilter.class)
                .exceptionHandling(errors -> errors
                    .authenticationEntryPoint((request,response,error) -> OnboardingErrors.write(request,response,401,"UNAUTHENTICATED"))
                    .accessDeniedHandler((request,response,error) -> OnboardingErrors.write(request,response,403,"FORBIDDEN")))
                .authorizeHttpRequests(authorize -> authorize
                    .requestMatchers("/api/v1/players/me/onboarding").access((auth,context) ->
                        new AuthorizationDecision(onboarding.allowed(auth.get(),context.getRequest(),false)
                            && rewards.publicApi(auth.get())))
                    .requestMatchers("/internal/v1/players/*/onboarding").access((auth,context) ->
                        new AuthorizationDecision(onboarding.allowed(auth.get(),context.getRequest(),true)))
                    .requestMatchers("/internal/v1/encounter-standing/*").access((auth,context) ->
                        new AuthorizationDecision(rewards.internal(auth.get(),context.getRequest())))
                    .requestMatchers("/internal/**").denyAll()
                    .anyRequest().access((auth,context) -> new AuthorizationDecision(rewards.publicApi(auth.get()))))
                .oauth2ResourceServer(resourceServer -> resourceServer
                    .authenticationEntryPoint((request,response,error) -> OnboardingErrors.write(request,response,401,"UNAUTHENTICATED"))
                    .accessDeniedHandler((request,response,error) -> OnboardingErrors.write(request,response,403,"FORBIDDEN"))
                    .jwt(jwt -> jwt.jwtAuthenticationConverter(token -> {
                    var now = java.time.Instant.now();
                    if (token.getExpiresAt() == null || token.getIssuedAt() == null
                            || !token.getExpiresAt().isAfter(token.getIssuedAt())
                            || token.getExpiresAt().isBefore(now.minusSeconds(30))
                            || token.getIssuedAt().isAfter(now.plusSeconds(30))
                            || (token.getNotBefore() != null && token.getNotBefore().isAfter(now.plusSeconds(30)))) {
                        throw new InvalidBearerTokenException("Valid exp and iat claims are required");
                    }
                    if (token.getSubject() == null || token.getSubject().isBlank()) {
                        throw new InvalidBearerTokenException("A nonblank subject claim is required");
                    }
                    return authenticationConverter.convert(token);
                })))
                .build();
    }
}
