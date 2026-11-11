package it.unipi.monstertamers.playerservice;

import static org.assertj.core.api.Assertions.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.*;
import javax.net.ssl.SSLContext;
import com.sun.net.httpserver.*;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;
import it.unipi.monstertamers.playerservice.onboarding.*;
import static it.unipi.monstertamers.playerservice.onboarding.Onboarding.*;

@EnabledIfSystemProperty(named="player.onboarding.live",matches="true")
class PlayerOnboardingLiveTests {
    @TempDir Path temp;
    @Test void postmanVerifiesHttpsPendingReceiptCompletionAndRestart() throws Exception {
        var tls=OnboardingTlsFixture.create(temp,"live","dns:localhost,ip:127.0.0.1");
        var original=SSLContext.getDefault();
        var originalSocketFactory=javax.net.ssl.HttpsURLConnection.getDefaultSSLSocketFactory();
        SSLContext.setDefault(tls.context());
        javax.net.ssl.HttpsURLConnection.setDefaultSSLSocketFactory(tls.context().getSocketFactory());
        var fixture=HttpsServer.create(new InetSocketAddress("127.0.0.1",0),0);
        fixture.setHttpsConfigurator(new HttpsConfigurator(tls.context()));
        ConfigurableApplicationContext app=null;
        var available=new AtomicBoolean();var effects=new AtomicInteger();
        var receipts=new ConcurrentHashMap<UUID,Receipt>();var applicationOrigin=new AtomicReference<String>();
        var providerError=new AtomicReference<Throwable>();
        try(var db=new PostgreSQLContainer("postgres:16-alpine").withDatabaseName("player_db")
                .withUsername("postgres").withPassword("admin-test").withInitScript("db/init-player-roles.sql")) {
            var signing=new RSAKeyGenerator(2048).keyID("live").generate();
            String issuer="https://127.0.0.1:"+fixture.getAddress().getPort();
            String providerToken=token(signing,issuer,"player-account","player-service",List.of("collection-service","collection-service-internal"),"collection:starter-grant:write");
            String collectionToken=token(signing,issuer,"collection-account","collection-service",List.of("player-test","player-service-internal"),"player:onboarding:read");
            byte[] publicKeys=new JWKSet(signing.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            fixture.createContext("/jwks",e->{e.getResponseHeaders().set("Content-Type","application/json");e.sendResponseHeaders(200,publicKeys.length);try(var out=e.getResponseBody()){out.write(publicKeys);}});
            fixture.createContext("/internal/v1/players/",e->{
                try {
                    if(!("Bearer "+providerToken).equals(e.getRequestHeaders().getFirst("Authorization"))){e.sendResponseHeaders(401,-1);return;}
                    if(!available.get()){e.sendResponseHeaders(503,-1);return;}
                    var parts=e.getRequestURI().getPath().split("/");UUID player=UUID.fromString(parts[4]);
                    var command=OnboardingJson.mapper().readTree(e.getRequestBody());
                    var read=java.net.http.HttpClient.newHttpClient().send(java.net.http.HttpRequest.newBuilder(URI.create(applicationOrigin.get()+"/internal/v1/players/"+player+"/onboarding"))
                            .header("Authorization","Bearer "+collectionToken).GET().build(),java.net.http.HttpResponse.BodyHandlers.ofString());
                    assertThat(read.statusCode()).isEqualTo(200);var source=OnboardingJson.mapper().readTree(read.body());
                    assertThat(command.size()).isEqualTo(3);
                    for(String field:List.of("grantId","rulesVersion","starterPolicyDigest"))assertThat(command.path(field)).isEqualTo(source.path(field));
                    var intent=new Intent(player,UUID.fromString(source.path("grantId").asText()),source.path("rulesVersion").asText(),source.path("starterPolicyDigest").asText());
                    var receipt=receipts.computeIfAbsent(player,p->{effects.incrementAndGet();return PlayerOnboardingPersistenceTests.receipt(intent);});
                    byte[] response=OnboardingJson.mapper().writeValueAsString(receipt).getBytes(StandardCharsets.UTF_8);
                    e.getResponseHeaders().set("Content-Type","application/json");e.sendResponseHeaders(201,response.length);try(var out=e.getResponseBody()){out.write(response);}
                }catch(Throwable error){providerError.set(error);e.sendResponseHeaders(500,-1);}finally{e.close();}
            });fixture.start();db.start();
            var admin=new JdbcTemplate(new DriverManagerDataSource(db.getJdbcUrl(),"player_migrator","migration-test-password"));
            assertThat(PlayerMigrationCommand.run(Map.of("PLAYER_DB_URL",db.getJdbcUrl(),"PLAYER_DB_MIGRATION_USER","player_migrator",
                    "PLAYER_DB_MIGRATION_PASSWORD","migration-test-password","PLAYER_DB_RUNTIME_USER","player_runtime"),System.err)).isZero();
            Path credential=temp.resolve("provider-token");Files.writeString(credential,providerToken);
            Map<String,Object> config=new LinkedHashMap<>();
            config.put("server.address","127.0.0.1");config.put("server.port","0");config.put("server.ssl.enabled","true");
            config.put("server.ssl.key-store",tls.store().toUri().toString());config.put("server.ssl.key-store-password",tls.password());config.put("server.ssl.key-store-type","PKCS12");
            config.put("PLAYER_OIDC_ISSUER",issuer);config.put("PLAYER_OIDC_JWK_SET_URI",issuer+"/jwks");config.put("PLAYER_OIDC_AUDIENCE","player-test");
            config.put("spring.datasource.url",db.getJdbcUrl());config.put("spring.datasource.username","player_runtime");config.put("spring.datasource.password","runtime-test-password");
            config.put("player.onboarding.worker-enabled","false");config.put("player.onboarding.collection-subject","collection-account");
            config.put("player.onboarding.collection-origin",issuer);config.put("player.onboarding.collection-token-file",credential.toString());
            config.put("player.onboarding.collection-certificate",tls.certificate().toString());
            app=start(config);applicationOrigin.set(origin(app));
            Map<String,String> values=new LinkedHashMap<>();values.put("baseUrl",origin(app));
            values.put("userToken",token(signing,issuer,"human","hollow-parley-web",List.of("player-test"),null));
            values.put("otherToken",token(signing,issuer,"other-human","hollow-parley-web",List.of("player-test"),null));
            values.put("collectionToken",collectionToken);values.put("wrongScopeToken",token(signing,issuer,"collection-account","collection-service",List.of("player-test","player-service-internal"),"player:standing:read"));
            Path environment=temp.resolve("environment.json");writeEnvironment(environment,values);
            runNewman("Pending",environment,tls.certificate());
            assertThat(app.getBean(OnboardingService.class).retryOne()).isTrue();
            assertThat(admin.queryForObject("SELECT count(*) FROM player_service.starter_onboarding WHERE receipt IS NULL",Integer.class)).isEqualTo(1);
            available.set(true);admin.update("UPDATE player_service.starter_onboarding SET next_attempt_at=clock_timestamp()-interval '1 second'");
            assertThat(app.getBean(OnboardingService.class).retryOne()).isTrue();
            assertThat(providerError.get()).isNull();assertThat(effects).hasValue(1);
            runNewman("Ready",environment,tls.certificate());
            app.close();app=null;available.set(false);
            app=start(config);applicationOrigin.set(origin(app));
            var tree=OnboardingJson.mapper().readTree(Files.readString(environment));
            for(var item:tree.path("values"))values.put(item.path("key").asText(),item.path("value").asText());
            values.put("baseUrl",origin(app));writeEnvironment(environment,values);
            runNewman("Ready",environment,tls.certificate());assertThat(effects).hasValue(1);
        } finally {
            if(app!=null)app.close();fixture.stop(0);SSLContext.setDefault(original);
            javax.net.ssl.HttpsURLConnection.setDefaultSSLSocketFactory(originalSocketFactory);
        }
    }
    static ConfigurableApplicationContext start(Map<String,Object> config){return new SpringApplication(PlayerServiceApplication.class).run(config.entrySet().stream().map(e->"--"+e.getKey()+"="+e.getValue()).toArray(String[]::new));}
    static String origin(ConfigurableApplicationContext app){return "https://127.0.0.1:"+((WebServerApplicationContext)app).getWebServer().getPort();}
    static String token(RSAKey key,String issuer,String subject,String azp,List<String> audiences,String scope) throws Exception {
        var now=Instant.now();var claims=new JWTClaimsSet.Builder().issuer(issuer).subject(subject).audience(audiences).claim("azp",azp)
                .issueTime(Date.from(now.minusSeconds(1))).expirationTime(Date.from(now.plusSeconds(300)));
        if(scope!=null)claims.claim("scope",scope);
        var jwt=new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(),claims.build());jwt.sign(new RSASSASigner(key));return jwt.serialize();
    }
    static void writeEnvironment(Path file,Map<String,String> values) throws Exception {
        Files.writeString(file,OnboardingJson.mapper().writeValueAsString(Map.of("name","disposable","values",values.entrySet().stream().map(e->Map.of("key",e.getKey(),"value",e.getValue(),"enabled",true)).toList())));
    }
    void runNewman(String folder,Path environment,Path certificate) throws Exception {
        Path report=temp.resolve("report-"+folder+".json");
        OnboardingTlsFixture.execute(temp.resolve("newman.log"),List.of(System.getProperty("player.newman","newman"),"run",
                "../../tests/collections/player-onboarding.postman_collection.json","--folder",folder,"-e",environment.toString(),
                "--export-environment",environment.toString(),"--ssl-extra-ca-certs",certificate.toString(),"--reporters","json","--reporter-json-export",report.toString()));
        var result=OnboardingJson.mapper().readTree(Files.readString(report)).path("run");
        assertThat(result.path("failures").size()).isZero();
        assertThat(result.path("stats").path("requests").path("total").asInt()).isEqualTo(folder.equals("Pending")?16:3);
    }
}
