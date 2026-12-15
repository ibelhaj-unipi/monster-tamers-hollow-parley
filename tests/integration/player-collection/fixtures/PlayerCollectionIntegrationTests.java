package it.unipi.monstertamers.playerservice;

import static org.assertj.core.api.Assertions.*;
import static it.unipi.monstertamers.playerservice.onboarding.Onboarding.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.KeyStore;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.*;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.sun.net.httpserver.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import it.unipi.monstertamers.playerservice.onboarding.*;

@EnabledIfSystemProperty(named="player.collection.integration",matches="true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PlayerCollectionIntegrationTests {
    Path temp;
    PostgreSQLContainer playerDb,collectionDb;
    JdbcTemplate playerAdmin,collectionRuntime,collectionAdmin;
    ConfigurableApplicationContext app;
    DurableCollectionFixture collection;
    HttpsServer identity;
    RSAKey signing;
    OnboardingTlsFixture playerTls,collectionTls;
    SSLContext oldContext;SSLSocketFactory oldSocketFactory;
    HttpClient http;
    String issuer,serviceToken,sourceToken;
    String collectionDbUrl;
    Map<String,Object> config;

    @BeforeAll void start() throws Exception {
        start(null, null);
    }
    void start(String externalPlayerUrl, String externalCollectionUrl) throws Exception {
        if(temp==null)temp=Files.createTempDirectory("player-collection-integration-");
        playerTls=OnboardingTlsFixture.create(temp,"identity-player","dns:localhost,ip:127.0.0.1");
        collectionTls=OnboardingTlsFixture.create(temp,"collection","dns:localhost,ip:127.0.0.1");
        oldContext=SSLContext.getDefault();oldSocketFactory=HttpsURLConnection.getDefaultSSLSocketFactory();
        var trusted=KeyStore.getInstance(KeyStore.getDefaultType());trusted.load(null,null);
        var certificateFactory=java.security.cert.CertificateFactory.getInstance("X.509");
        for(var fixture:List.of(playerTls,collectionTls))try(var in=Files.newInputStream(fixture.certificate())){
            trusted.setCertificateEntry(fixture.certificate().getFileName().toString(),certificateFactory.generateCertificate(in));
        }
        var managers=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());managers.init(trusted);
        var context=SSLContext.getInstance("TLS");context.init(null,managers.getTrustManagers(),null);
        SSLContext.setDefault(context);HttpsURLConnection.setDefaultSSLSocketFactory(context.getSocketFactory());
        http=HttpClient.newBuilder().sslContext(context).connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();
        signing=new RSAKeyGenerator(2048).keyID("integration").generate();
        identity=HttpsServer.create(new InetSocketAddress("127.0.0.1",0),0);
        issuer="https://127.0.0.1:"+identity.getAddress().getPort();
        identity.setHttpsConfigurator(new HttpsConfigurator(playerTls.context()));
        identity.createContext("/jwks",e->{byte[] keys=new JWKSet(signing.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            e.getResponseHeaders().set("Content-Type","application/json");e.sendResponseHeaders(200,keys.length);try(var out=e.getResponseBody()){out.write(keys);}});identity.start();
        serviceToken=token("player-account","player-service",List.of("collection-service","collection-service-internal"),"collection:starter-grant:write");
        sourceToken=token("collection-account","collection-service",List.of("player-test","player-service-internal"),"player:onboarding:read");
        String playerDbUrl;
        if (externalPlayerUrl == null) {
            playerDb=new PostgreSQLContainer("postgres:16-alpine").withDatabaseName("player_db").withUsername("postgres")
                    .withPassword(UUID.randomUUID().toString()).withInitScript("db/init-player-roles.sql");playerDb.start();
            collectionDb=new PostgreSQLContainer("postgres:16-alpine").withDatabaseName("collection_db").withUsername("postgres")
                    .withPassword(UUID.randomUUID().toString());collectionDb.start();
            playerDbUrl = playerDb.getJdbcUrl();
            collectionDbUrl = collectionDb.getJdbcUrl();
            collectionAdmin=jdbc(collectionDb,collectionDb.getUsername(),collectionDb.getPassword());
        } else {
            playerDbUrl = externalPlayerUrl;
            collectionDbUrl = externalCollectionUrl;
            collectionAdmin = jdbc(collectionDbUrl, "postgres", System.getenv("COLLECTION_TEST_DB_ADMIN_PASSWORD"));
        }
        playerAdmin=jdbc(playerDbUrl,"player_migrator","migration-test-password");
        String runtimePassword=UUID.randomUUID().toString(),migrationPassword=UUID.randomUUID().toString();
        collectionAdmin.execute("REVOKE ALL ON DATABASE collection_db FROM PUBLIC");
        collectionAdmin.execute("CREATE ROLE fixture_migrator LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD '"+migrationPassword+"'");
        collectionAdmin.execute("CREATE ROLE fixture_runtime LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD '"+runtimePassword+"'");
        collectionAdmin.execute("GRANT CONNECT ON DATABASE collection_db TO fixture_migrator,fixture_runtime");
        collectionAdmin.execute("REVOKE CREATE ON SCHEMA public FROM PUBLIC");
        collectionAdmin.execute("CREATE SCHEMA collection_fixture AUTHORIZATION fixture_migrator");
        var migration=jdbc(collectionDbUrl,"fixture_migrator",migrationPassword);
        migration.execute("CREATE TABLE collection_fixture.grants(player_id uuid PRIMARY KEY,receipt text NOT NULL)");
        migration.execute("CREATE TABLE collection_fixture.monsters(player_id uuid REFERENCES collection_fixture.grants(player_id),species text CHECK(species IN ('Mossgrum','Quillwick','Glimmoth')),bond integer NOT NULL CHECK(bond=1),PRIMARY KEY(player_id,species))");
        migration.execute("GRANT USAGE ON SCHEMA collection_fixture TO fixture_runtime");
        migration.execute("GRANT SELECT,INSERT ON ALL TABLES IN SCHEMA collection_fixture TO fixture_runtime");
        collectionRuntime=jdbc(collectionDbUrl,"fixture_runtime",runtimePassword);
        collection=new DurableCollectionFixture(collectionRuntime,signing,issuer,sourceToken,collectionTls,playerTls.context());collection.start();
        assertThat(PlayerMigrationCommand.run(Map.of("PLAYER_DB_URL",playerDbUrl,"PLAYER_DB_MIGRATION_USER","player_migrator",
                "PLAYER_DB_MIGRATION_PASSWORD","migration-test-password","PLAYER_DB_RUNTIME_USER","player_runtime"),System.err)).isZero();
        Path credential=temp.resolve("player-token");Files.writeString(credential,serviceToken);
        config=new LinkedHashMap<>();
        config.put("server.address","127.0.0.1");config.put("server.port","0");config.put("server.ssl.enabled","true");
        config.put("server.ssl.key-store",playerTls.store().toUri().toString());config.put("server.ssl.key-store-password",playerTls.password());config.put("server.ssl.key-store-type","PKCS12");
        config.put("PLAYER_OIDC_ISSUER",issuer);config.put("PLAYER_OIDC_JWK_SET_URI",issuer+"/jwks");config.put("PLAYER_OIDC_AUDIENCE","player-test");
        config.put("spring.datasource.url",playerDbUrl);config.put("spring.datasource.username","player_runtime");config.put("spring.datasource.password","runtime-test-password");
        config.put("player.onboarding.worker-enabled","false");config.put("player.onboarding.collection-subject","collection-account");
        config.put("player.onboarding.collection-origin",collection.origin());config.put("player.onboarding.collection-token-file",credential.toString());
        config.put("player.onboarding.collection-certificate",collectionTls.certificate().toString());restartPlayer();
    }
    static JdbcTemplate jdbc(PostgreSQLContainer db,String user,String password){return jdbc(db.getJdbcUrl(),user,password);}
    static JdbcTemplate jdbc(String url,String user,String password){return new JdbcTemplate(new DriverManagerDataSource(url,user,password));}
    void restartPlayer(){if(app!=null)app.close();app=PlayerOnboardingLiveTests.start(config);collection.playerOrigin.set(PlayerOnboardingLiveTests.origin(app));}
    String token(String sub,String azp,List<String> audiences,String scope) throws Exception {return PlayerOnboardingLiveTests.token(signing,issuer,sub,azp,audiences,scope);}
    String user(String subject) throws Exception {return token(subject,"hollow-parley-web",List.of("player-test"),null);}
    HttpResponse<String> request(String origin,String method,String path,String token,String body,String key) throws Exception {
        var builder=HttpRequest.newBuilder(URI.create(origin+path)).timeout(Duration.ofSeconds(15));
        if(token!=null)builder.header("Authorization","Bearer "+token);
        if(key!=null)builder.header("Idempotency-Key",key);
        if(body!=null)builder.header("Content-Type","application/json");
        return http.send(builder.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());
    }
    HttpResponse<String> player(String method,String path,String token,String body,String key) throws Exception {return request(PlayerOnboardingLiveTests.origin(app),method,path,token,body,key);}
    JsonNode json(HttpResponse<String> result){return OnboardingJson.mapper().readTree(result.body());}
    record Human(String token,UUID id,String command,String ack){}
    Human provision() throws Exception {
        String token=user(UUID.randomUUID().toString());
        assertThat(player("POST","/api/v1/players/me",token,null,null).statusCode()).isEqualTo(201);
        var state=json(player("GET","/api/v1/players/me/state",token,null,null));UUID id=UUID.fromString(state.path("playerId").asText());
        assertThat(state.path("onboardingStatus").asText()).isEqualTo("NOT_STARTED");assertThat(collection.read(id)).isNull();
        assertThat(player("PUT","/api/v1/players/me/charter",token,"{\"charter\":\"MEDIATOR\"}",null).statusCode()).isEqualTo(201);
        var ack=player("POST","/api/v1/players/me/onboarding",token,"{\"rulesVersion\":\"v1.0\"}","initial");assertThat(ack.statusCode()).isEqualTo(202);
        String grant=json(ack).path("onboardingId").asText();
        return new Human(token,id,OnboardingJson.mapper().writeValueAsString(Map.of("grantId",grant,"rulesVersion",RULES,"starterPolicyDigest",POLICY)),ack.body());
    }
    void pending(Human human) throws Exception {assertThat(json(player("GET","/api/v1/players/me/state",human.token,null,null)).path("onboardingStatus").asText()).isEqualTo("PENDING");}
    void ready(Human human) throws Exception {
        var state=json(player("GET","/api/v1/players/me/state",human.token,null,null));assertThat(state.path("onboardingStatus").asText()).isEqualTo("READY");
        assertThat(state.path("standing").asText()).isEqualTo("0");assertThat(state.path("rank").asInt()).isEqualTo(1);
        var receipt=OnboardingJson.mapper().readValue(collection.read(human.id),Receipt.class);
        verify(new Intent(human.id,UUID.fromString(jsonString(human.command,"grantId")),RULES,POLICY),receipt);
        assertThat(collectionRuntime.queryForObject("SELECT count(*) FROM collection_fixture.monsters WHERE player_id=? AND bond=1",Integer.class,human.id)).isEqualTo(3);
    }
    String jsonString(String body,String key){return OnboardingJson.mapper().readTree(body).path(key).asText();}
    void retry(){playerAdmin.update("UPDATE player_service.starter_onboarding SET next_attempt_at=clock_timestamp()-interval '1 second' WHERE receipt IS NULL");assertThat(app.getBean(OnboardingService.class).retryOne()).isTrue();}
    @AfterEach void fixtureHealthy(){assertThat(collection.failure.get()).isNull();}

    @Test void concurrentGrantReplayIsolationAndDurableRestart() throws Exception {
        var alice=provision();var bob=provision();pending(alice);
        var pool=Executors.newFixedThreadPool(8);
        List<HttpResponse<String>> responses=new ArrayList<>();
        try {
            var gate=new CountDownLatch(1);var tasks=new ArrayList<Future<HttpResponse<String>>>();
            for(int n=0;n<12;n++)tasks.add(pool.submit(()->{gate.await();return request(collection.origin(),"PUT","/internal/v1/players/"+alice.id+"/starter-grant",serviceToken,alice.command,null);}));
            gate.countDown();for(var task:tasks)responses.add(task.get(30,TimeUnit.SECONDS));
        }finally{pool.shutdownNow();}
        assertThat(responses).allSatisfy(r->assertThat(r.statusCode()).isIn(200,201));
        assertThat(responses.stream().filter(r->r.statusCode()==201).count()).isEqualTo(1);
        assertThat(responses.stream().map(HttpResponse::body).distinct().count()).isEqualTo(1);
        String receipt=responses.getFirst().body();retry();retry();ready(alice);ready(bob);
        assertThat(collection.read(bob.id)).isNotEqualTo(receipt);
        assertThat(player("POST","/api/v1/players/me/onboarding",alice.token,"{\"rulesVersion\":\"v1.0\"}","another").body()).isEqualTo(alice.ack);
        assertThat(player("POST","/api/v1/players/me/onboarding",bob.token,"{\"rulesVersion\":\"v1.0\",\"playerId\":\""+alice.id+"\"}","tamper").statusCode()).isEqualTo(400);
        int reads=collection.sourceReads.get();collection.playerOrigin.set("https://127.0.0.1:1");
        assertThat(request(collection.origin(),"PUT","/internal/v1/players/"+alice.id+"/starter-grant",serviceToken,alice.command,null).body()).isEqualTo(receipt);
        assertThat(collection.sourceReads.get()).isEqualTo(reads);
        var conflicting=alice.command.replace(jsonString(alice.command,"grantId"),UUID.randomUUID().toString());
        assertThat(request(collection.origin(),"PUT","/internal/v1/players/"+alice.id+"/starter-grant",serviceToken,conflicting,null).statusCode()).isEqualTo(409);
        assertThatThrownBy(()->collectionRuntime.update("UPDATE collection_fixture.grants SET receipt='{}' WHERE player_id=?",alice.id)).hasRootCauseMessage("ERROR: permission denied for table grants");
        collection.stop();collectionDb.getDockerClient().restartContainerCmd(collectionDb.getContainerId()).exec();refreshDatabase(collectionDb,collectionRuntime,collectionAdmin);awaitDatabase(collectionRuntime);
        collection.start();app.close();app=null;
        playerDb.getDockerClient().restartContainerCmd(playerDb.getContainerId()).exec();config.put("spring.datasource.url",refreshDatabase(playerDb,playerAdmin));awaitDatabase(playerAdmin);restartPlayer();
        ready(alice);ready(bob);assertThat(collection.read(alice.id)).isEqualTo(receipt);
    }
    @Test void lostAcknowledgementThenProviderRestartRecoversOriginalReceipt() throws Exception {
        var human=provision();collection.dropAcknowledgement.set(true);
        try {retry();pending(human);assertThat(collection.read(human.id)).isNotNull();}
        finally{collection.dropAcknowledgement.set(false);}
        String receipt=collection.read(human.id);collection.stop();retry();pending(human);collection.start();retry();ready(human);
        assertThat(collection.read(human.id)).isEqualTo(receipt);
    }
    @Test void unverifiableReceiptRemainsPendingAndCanRecover() throws Exception {
        var human=provision();collection.corruptReceipt.set(true);
        try{retry();pending(human);}finally{collection.corruptReceipt.set(false);}
        retry();ready(human);
    }
    @Test void signedTokensStillNeedCorrectAudienceScopeAndIdentityAndTls() throws Exception {
        var human=provision();String path="/internal/v1/players/"+human.id+"/starter-grant";
        for(String denied:List.of("invalid",user("ordinary"),
                token("player-account","player-service",List.of("collection-service"),"collection:starter-grant:write"),
                token("player-account","player-service",List.of("collection-service","collection-service-internal"),"collection.internal"),
                token("other-account","player-service",List.of("collection-service","collection-service-internal"),"collection:starter-grant:write"))){
            assertThat(request(collection.origin(),"PUT",path,denied,human.command,null).statusCode()).isEqualTo(401);
        }
        assertThat(request(collection.origin(),"PUT",path,null,human.command,null).statusCode()).isEqualTo(401);
        String source="/internal/v1/players/"+human.id+"/onboarding";
        assertThat(player("GET",source,human.token,null,null).statusCode()).isEqualTo(403);
        for(String denied:List.of(token("collection-account","collection-service",List.of("player-test"),"player:onboarding:read"),
                token("collection-account","collection-service",List.of("player-test","player-service-internal"),"player:standing:read")))
            assertThat(player("GET",source,denied,null,null).statusCode()).isEqualTo(403);
        var empty=KeyStore.getInstance(KeyStore.getDefaultType());empty.load(null,null);
        var trust=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());trust.init(empty);
        var untrusted=SSLContext.getInstance("TLS");untrusted.init(null,trust.getTrustManagers(),null);
        assertThatThrownBy(()->HttpClient.newBuilder().sslContext(untrusted).build().send(HttpRequest.newBuilder(URI.create(collection.origin()+path)).GET().build(),HttpResponse.BodyHandlers.ofString())).isInstanceOf(javax.net.ssl.SSLException.class);
        assertThat(collection.read(human.id)).isNull();retry();ready(human);
    }
    static String refreshDatabase(PostgreSQLContainer db,JdbcTemplate... clients) {
        var bindings=db.getDockerClient().inspectContainerCmd(db.getContainerId()).exec().getNetworkSettings().getPorts().getBindings();
        var port=bindings.entrySet().stream().filter(e->e.getKey().getPort()==5432).findFirst().orElseThrow().getValue()[0].getHostPortSpec();
        String url="jdbc:postgresql://"+db.getHost()+":"+port+"/"+db.getDatabaseName();
        for(var client:clients)((DriverManagerDataSource)client.getDataSource()).setUrl(url);
        return url;
    }
    static void awaitDatabase(JdbcTemplate db) throws Exception {
        long deadline=System.nanoTime()+Duration.ofSeconds(30).toNanos();
        while(true)try{assertThat(db.queryForObject("SELECT 1",Integer.class)).isEqualTo(1);return;}
        catch(org.springframework.dao.DataAccessException unavailable){if(System.nanoTime()>deadline)throw unavailable;Thread.sleep(100);}
    }
    @AfterAll void stop(){
        if(app!=null)app.close();if(collection!=null)collection.close();if(identity!=null)identity.stop(0);
        if(playerDb!=null)playerDb.stop();if(collectionDb!=null)collectionDb.stop();
        if(oldContext!=null)SSLContext.setDefault(oldContext);if(oldSocketFactory!=null)HttpsURLConnection.setDefaultSSLSocketFactory(oldSocketFactory);
        if(temp!=null)try(var paths=Files.walk(temp)){for(var p:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}catch(java.io.IOException error){throw new IllegalStateException("Could not clean ephemeral integration credentials",error);}
    }
}
