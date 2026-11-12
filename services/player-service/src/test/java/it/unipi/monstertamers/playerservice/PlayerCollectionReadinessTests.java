package it.unipi.monstertamers.playerservice;

import static org.assertj.core.api.Assertions.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import com.sun.net.httpserver.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import it.unipi.monstertamers.playerservice.onboarding.*;
import it.unipi.monstertamers.playerservice.player.persistence.*;
import it.unipi.monstertamers.playerservice.player.domain.Charter;

@SpringBootTest(properties="player.onboarding.worker-enabled=false")
@Testcontainers
class PlayerCollectionReadinessTests {
    @Container static final PostgreSQLContainer DB=new PostgreSQLContainer("postgres:16-alpine")
            .withDatabaseName("player_db").withUsername("postgres").withPassword("admin-test")
            .withInitScript("db/init-player-roles.sql");
    static Path temp,token;
    static OnboardingTlsFixture tls;
    static HttpsServer server;
    static final AtomicReference<Response> response=new AtomicReference<>(new Response(404,"{}"));
    static final AtomicReference<String> path=new AtomicReference<>(),authorization=new AtomicReference<>();
    static final AtomicReference<Throwable> fixtureFailure=new AtomicReference<>();
    static final AtomicInteger calls=new AtomicInteger(),legacyCalls=new AtomicInteger();
    @Autowired PlayerRepository players;
    @Autowired PlayerStateRepository states;
    @Autowired OnboardingRepository onboarding;
    @Autowired OnboardingService service;
    @Autowired JdbcTemplate runtime;

    @DynamicPropertySource static void configure(DynamicPropertyRegistry r) {
        r.add("PLAYER_OIDC_ISSUER",()->"https://identity.example");r.add("PLAYER_OIDC_JWK_SET_URI",()->"https://identity.example/jwks");r.add("PLAYER_OIDC_AUDIENCE",()->"player-test");
        r.add("spring.datasource.url",DB::getJdbcUrl);r.add("spring.datasource.username",()->"player_runtime");r.add("spring.datasource.password",()->"runtime-test-password");
        r.add("spring.flyway.enabled",()->"true");r.add("spring.flyway.url",DB::getJdbcUrl);r.add("spring.flyway.user",()->"player_migrator");r.add("spring.flyway.password",()->"migration-test-password");
        r.add("spring.flyway.default-schema",()->"player_service");r.add("spring.flyway.schemas",()->"player_service");r.add("spring.flyway.placeholders.runtime-role",()->"player_runtime");
        r.add("player.onboarding.collection-origin",PlayerCollectionReadinessTests::origin);
        r.add("player.onboarding.collection-token-file",()->{fixture();return token.toString();});
        r.add("player.onboarding.collection-certificate",()->{fixture();return tls.certificate().toString();});
    }
    static synchronized void fixture() {
        if(server!=null)return;
        try {
            temp=Files.createTempDirectory("player-collection-readiness-");
            tls=OnboardingTlsFixture.create(temp,"provider","dns:localhost,ip:127.0.0.1");
            token=temp.resolve("token");Files.writeString(token,"fixture-player-service-credential");
            server=HttpsServer.create(new InetSocketAddress("127.0.0.1",0),0);server.setHttpsConfigurator(new HttpsConfigurator(tls.context()));
            server.createContext("/",e->{
                try {
                calls.incrementAndGet();path.set(e.getRequestURI().getPath());authorization.set(e.getRequestHeaders().getFirst("Authorization"));
                if(path.get().startsWith("/api/v1/internal/"))legacyCalls.incrementAndGet();
                assertThat(e.getRequestMethod()).isEqualTo("PUT");
                var command=OnboardingJson.mapper().readTree(e.getRequestBody());assertThat(command.size()).isEqualTo(3);
                assertThat(command.has("speciesId")).isFalse();
                var reply=response.get();byte[] bytes=reply.body().getBytes(StandardCharsets.UTF_8);
                e.getResponseHeaders().set("Content-Type","application/json");e.sendResponseHeaders(reply.status(),bytes.length);
                try(var out=e.getResponseBody()){out.write(bytes);}
                } catch(Throwable error) {fixtureFailure.set(error);e.close();}
            });server.start();
        }catch(Exception error){throw new IllegalStateException("Could not start controlled Collection fixture",error);}
    }
    static String origin(){fixture();return "https://127.0.0.1:"+server.getAddress().getPort();}
    @BeforeEach void clean() {
        var migration=new JdbcTemplate(new DriverManagerDataSource(DB.getJdbcUrl(),"player_migrator","migration-test-password"));
        migration.execute("TRUNCATE player_service.onboarding_requests,player_service.starter_onboarding,player_service.player_state,player_service.players CASCADE");
        calls.set(0);legacyCalls.set(0);path.set(null);authorization.set(null);fixtureFailure.set(null);
    }
    @AfterAll static void stop() throws Exception {
        if(server!=null)server.stop(0);
        if(temp!=null)try(var paths=Files.walk(temp)){for(var p:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}
    }
    void rejectedProviderLeavesStablePending(int status,String body) {
        String subject=UUID.randomUUID().toString();UUID player=players.createOrGet("https://identity.example",subject,null).playerId();
        states.initialize(player);states.selectCharter(player,Charter.MEDIATOR);
        var ack=service.start("https://identity.example",subject,"first",Onboarding.RULES);response.set(new Response(status,body));
        assertThat(service.retryOne()).isTrue();
        assertThat(states.find(player).orElseThrow().onboardingStatus()).isEqualTo("PENDING");
        assertThat(states.find(player).orElseThrow().standing()).isEqualTo("0");
        assertThat(runtime.queryForObject("SELECT count(*) FROM player_service.starter_onboarding WHERE player_id=? AND receipt IS NOT NULL",Integer.class,player)).isZero();
        assertThat(service.start("https://identity.example",subject,"second",Onboarding.RULES)).isEqualTo(ack);
        assertThat(onboarding.source(player).grantId()).isEqualTo(ack.onboardingId());
        assertThat(path.get()).isEqualTo("/internal/v1/players/"+player+"/starter-grant");
        assertThat(authorization.get()).isEqualTo("Bearer fixture-player-service-credential");
        assertThat(calls).hasValue(1);assertThat(legacyCalls).hasValue(0);
        assertThat(fixtureFailure.get()).isNull();
        assertThat(service.retryOne()).isFalse();
    }
    @Test void missingProviderEndpointDoesNotFallBackToGenericGrant() {
        rejectedProviderLeavesStablePending(404,"{\"status\":404,\"title\":\"Not Found\"}");
    }
    @Test void incompatibleServiceScopeDoesNotTriggerCredentialDowngrade() {
        rejectedProviderLeavesStablePending(403,"{\"status\":403,\"title\":\"Forbidden\"}");
    }
    @Test void legacySingleMonsterBodyIsNotAcceptedAsAStarterReceipt() {
        rejectedProviderLeavesStablePending(200,"{\"id\":\"10000000-0000-4000-8000-000000000099\",\"species\":{\"id\":\"10000000-0000-4000-8000-000000000001\",\"name\":\"Mossgrum\"},\"nickname\":null,\"bond\":0,\"obtainedAt\":\"2026-11-12T00:00:00Z\"}");
    }
    private record Response(int status,String body) { }
}
