package it.unipi.monstertamers.playerservice;

import static org.assertj.core.api.Assertions.*;
import java.net.*;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import it.unipi.monstertamers.playerservice.onboarding.OnboardingService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Acceptance checks against an external, unmodified Collection artifact; failures are not mock successes. */
@EnabledIfSystemProperty(named="collection.provider.contract",matches="true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CollectionProviderContractTests {
    final PlayerCollectionIntegrationTests harness=new PlayerCollectionIntegrationTests();
    Process provider;
    String origin;
    Path temp;
    ProcessBuilder launch;
    OnboardingTlsFixture alternatePlayerTls;
    OnboardingTlsFixture tokenIssuerTls;
    OnboardingTlsFixture replacementIssuerTls;
    OnboardingTlsFixture expiredIssuerTls;
    OnboardingTlsFixture untrustedIssuerTls;
    HttpsServer tokenIssuer;
    int tokenIssuerPort;
    String tokenIssuerBasicAuth;
    final AtomicInteger issuerRequests = new AtomicInteger();
    @BeforeAll void start() throws Exception {
        String configured=System.getProperty("collection.provider.jar");
        assertThat(configured).as("Set -Dcollection.provider.jar to the reviewed Collection boot jar").isNotBlank();
        Path jar=Path.of(configured).toAbsolutePath();assertThat(jar).isRegularFile();
        temp=Files.createTempDirectory("collection-provider-contract-");harness.temp=temp;
        String playerDb = System.getProperty("collection.provider.player-db");
        String collectionDb = System.getProperty("collection.provider.collection-db");
        if (playerDb != null || collectionDb != null) {
            assertThat(playerDb).matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/player_db");
            assertThat(collectionDb).matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/collection_db");
            assertThat(System.getenv("COLLECTION_TEST_DB_ADMIN_PASSWORD")).isNotBlank();
        }
        harness.start(playerDb, collectionDb);
        String migrationPassword=UUID.randomUUID().toString(),runtimePassword=UUID.randomUUID().toString();
        var admin=harness.collectionAdmin;
        admin.execute("CREATE ROLE collection_migrator LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD '"+migrationPassword+"'");
        admin.execute("CREATE ROLE collection_runtime LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD '"+runtimePassword+"'");
        admin.execute("GRANT CONNECT ON DATABASE collection_db TO collection_migrator,collection_runtime");
        admin.execute("CREATE SCHEMA collection_service AUTHORIZATION collection_migrator");
        Map<String,String> env=new HashMap<>();
        env.put("COLLECTION_DB_URL",harness.collectionDbUrl);env.put("COLLECTION_DB_MIGRATION_USER","collection_migrator");
        env.put("COLLECTION_DB_MIGRATION_PASSWORD",migrationPassword);env.put("COLLECTION_DB_RUNTIME_USER","collection_runtime");env.put("COLLECTION_DB_RUNTIME_PASSWORD",runtimePassword);
        env.put("COLLECTION_OIDC_ISSUER",harness.issuer);env.put("COLLECTION_OIDC_JWK_SET_URI",harness.issuer+"/jwks");env.put("COLLECTION_OIDC_AUDIENCE","collection-service");
        env.put("COLLECTION_OIDC_INTERNAL_AUDIENCE", "collection-service-internal");
        env.put("COLLECTION_STARTER_CALLER_AZP", "player-service");
        env.put("COLLECTION_STARTER_CALLER_SUB", "player-account");
        String playerOrigin = PlayerOnboardingLiveTests.origin(harness.app);
        String clientSecret = UUID.randomUUID().toString();
        tokenIssuerBasicAuth = "Basic " + Base64.getEncoder().encodeToString(
                ("collection-service:" + clientSecret).getBytes(StandardCharsets.UTF_8));
        String san = "dns:localhost,ip:127.0.0.1";
        tokenIssuerTls = OnboardingTlsFixture.create(temp, "token-issuer", san);
        replacementIssuerTls = OnboardingTlsFixture.create(temp, "replacement-issuer", san);
        expiredIssuerTls = OnboardingTlsFixture.create(temp, "expired-issuer", san, "-startdate", "-3d");
        untrustedIssuerTls = OnboardingTlsFixture.create(temp, "untrusted-issuer", san);
        useTokenIssuerTls(tokenIssuerTls);
        env.put("COLLECTION_PLAYER_ONBOARDING_URI", playerOrigin + "/internal/v1/players");
        env.put("COLLECTION_PLAYER_PROFILE_URI", playerOrigin + "/api/v1/players/me");
        // The provider selects a pin by hostname. Use distinct names on the same loopback network.
        env.put("COLLECTION_PLAYER_TOKEN_URI", "https://localhost:" + tokenIssuerPort + "/token");
        env.put("COLLECTION_PLAYER_TLS_CERTIFICATE_SHA256", leafPin(harness.playerTls));
        env.put("COLLECTION_IDENTITY_TLS_CERTIFICATE_SHA256", leafPin(tokenIssuerTls));
        // The fixture serves JWKS using the Player leaf, but Collection configures JWKS separately.
        env.put("COLLECTION_JWKS_TLS_CERTIFICATE_SHA256", leafPin(harness.playerTls));
        env.put("COLLECTION_STARTER_ENABLED", "true");
        env.put("COLLECTION_PLAYER_CLIENT_ID", "collection-service");
        env.put("COLLECTION_PLAYER_CLIENT_SECRET", clientSecret);
        var migration=new ProcessBuilder(java(),"-Dloader.main=it.unipi.monstertamers.collectionservice.CollectionMigrationCommand","-cp",jar.toString(),"org.springframework.boot.loader.launch.PropertiesLauncher");
        migration.environment().putAll(env);var job=migration.redirectErrorStream(true).redirectOutput(temp.resolve("migration.log").toFile()).start();
        try{assertThat(job.waitFor(60,TimeUnit.SECONDS)).isTrue();assertThat(job.exitValue()).as("Collection migration: %s",temp.resolve("migration.log")).isZero();}
        finally{if(job.isAlive())job.destroyForcibly();}
        int port;try(var socket=new ServerSocket(0,0,InetAddress.getByName("127.0.0.1"))){port=socket.getLocalPort();}
        origin="https://127.0.0.1:"+port;
        var trust=java.security.KeyStore.getInstance("PKCS12");trust.load(null,null);
        alternatePlayerTls = OnboardingTlsFixture.create(temp, "alternate-player", "dns:localhost,ip:127.0.0.1");
        // Both leaves pass ordinary trust and hostname validation. The source client must enforce the intended leaf.
        for (var fixture : List.of(harness.playerTls, alternatePlayerTls, tokenIssuerTls,
                replacementIssuerTls, expiredIssuerTls)) {
            try (var in = Files.newInputStream(fixture.certificate())) {
                trust.setCertificateEntry(fixture.certificate().getFileName().toString(),
                        java.security.cert.CertificateFactory.getInstance("X.509").generateCertificate(in));
            }
        }
        Path trustFile=temp.resolve("identity-trust.p12");String trustPassword=UUID.randomUUID().toString();
        try(var out=Files.newOutputStream(trustFile)){trust.store(out,trustPassword.toCharArray());}
        var providerKeys=java.security.KeyStore.getInstance("PKCS12");
        try(var in=Files.newInputStream(harness.collectionTls.store())){providerKeys.load(in,harness.collectionTls.password().toCharArray());}
        var providerKey=providerKeys.getKey(providerKeys.aliases().nextElement(),harness.collectionTls.password().toCharArray());
        Path providerKeyFile=temp.resolve("provider-key.pem");
        Files.writeString(providerKeyFile,"-----BEGIN PRIVATE KEY-----\n"+java.util.Base64.getMimeEncoder(64,new byte[]{10}).encodeToString(providerKey.getEncoded())+"\n-----END PRIVATE KEY-----\n");
        launch=new ProcessBuilder(java(),"-Djavax.net.ssl.trustStore="+trustFile,"-Djavax.net.ssl.trustStorePassword="+trustPassword,
                "-Djavax.net.ssl.trustStoreType=PKCS12","-jar",jar.toString(),"--server.address=127.0.0.1","--server.port="+port,
                "--server.ssl.enabled=true","--server.ssl.certificate="+harness.collectionTls.certificate(),"--server.ssl.certificate-private-key="+providerKeyFile);
        launch.environment().putAll(env);
        startProvider();
        harness.config.put("server.port", Integer.toString(URI.create(playerOrigin).getPort()));
        harness.config.put("player.onboarding.collection-origin", origin);
        harness.restartPlayer();
    }
    private static String leafPin(OnboardingTlsFixture tls) throws Exception {
        try (var input = Files.newInputStream(tls.certificate())) {
            var certificate = java.security.cert.CertificateFactory.getInstance("X.509")
                    .generateCertificate(input);
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded());
            return java.util.HexFormat.of().formatHex(digest);
        }
    }

    void useTokenIssuerTls(OnboardingTlsFixture tls) throws java.io.IOException {
        if (tokenIssuer != null) tokenIssuer.stop(0);
        tokenIssuer = HttpsServer.create(new InetSocketAddress("127.0.0.1", tokenIssuerPort), 0);
        tokenIssuerPort = tokenIssuer.getAddress().getPort();
        tokenIssuer.setHttpsConfigurator(new HttpsConfigurator(tls.context()));
        tokenIssuer.createContext("/token", exchange -> {
            try (exchange) {
                issuerRequests.incrementAndGet();
                String form = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                var parameters = Arrays.stream(form.split("&"))
                        .map(value -> URLDecoder.decode(value, StandardCharsets.UTF_8)).sorted().toList();
                if (!"POST".equals(exchange.getRequestMethod())
                        || !tokenIssuerBasicAuth.equals(exchange.getRequestHeaders().getFirst("Authorization"))
                        || !parameters.equals(List.of("grant_type=client_credentials", "scope=player:onboarding:read"))) {
                    exchange.sendResponseHeaders(401, -1);
                    return;
                }
                byte[] body = ("{\"access_token\":\"" + harness.sourceToken + "\"}").getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        tokenIssuer.start();
    }
    void startProvider() throws Exception {
        provider=launch.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(temp.resolve("provider.log").toFile())).start();
        long deadline=System.nanoTime()+Duration.ofSeconds(60).toNanos();
        while(true){
            if(!provider.isAlive())throw new IllegalStateException("Collection exited: "+Files.readString(temp.resolve("provider.log")));
            try{if(harness.request(origin,"GET","/api/v1/health",null,null,null).statusCode()==200)break;}
            catch(java.io.IOException starting){if(System.nanoTime()>deadline)throw starting;}
            if(System.nanoTime()>deadline)throw new IllegalStateException("Collection HTTPS did not become healthy");Thread.sleep(100);
        }
    }
    void stopProvider() throws Exception {
        if (provider != null && provider.isAlive()) {
            provider.destroy();
            if (!provider.waitFor(10, TimeUnit.SECONDS)) {
                provider.destroyForcibly();
                assertThat(provider.waitFor(10, TimeUnit.SECONDS)).isTrue();
            }
        }
    }
    String java(){return Path.of(System.getProperty("java.home"),"bin","java").toString();}
    @Test void approvedCanonicalGrantReturnsVerifiableImmutableReceipt() throws Exception {
        var human=harness.provision();String path="/internal/v1/players/"+human.id()+"/starter-grant";
        var relay = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        relay.setHttpsConfigurator(new HttpsConfigurator(harness.collectionTls.context()));
        var drop = new AtomicBoolean(true);
        var firstGrant = new AtomicReference<HttpResponse<String>>();
        var delivered = new AtomicReference<HttpResponse<String>>();
        var relayFailure = new AtomicReference<Exception>();
        relay.createContext(path, exchange -> {
            try (exchange) {
                String authorization = exchange.getRequestHeaders().getFirst("Authorization");
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                var response = harness.request(origin, exchange.getRequestMethod(), path, authorization.substring(7), body, null);
                if (response.statusCode() == 201) firstGrant.compareAndSet(null, response);
                if (drop.get()) return; // Collection has committed; close without sending HTTP response headers.
                delivered.set(response);
                byte[] receipt = response.body().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(response.statusCode(), receipt.length);
                exchange.getResponseBody().write(receipt);
            } catch (Exception error) {
                relayFailure.compareAndSet(null, error);
            }
        });
        relay.start();
        harness.config.put("player.onboarding.collection-origin", "https://127.0.0.1:" + relay.getAddress().getPort());
        try {
            harness.restartPlayer();
            retry(human.id());
            assertThat(relayFailure.get()).isNull();
            assertThat(firstGrant.get()).as("Collection committed before the relay dropped the HTTP response").isNotNull();
            harness.pending(human);
            assertThat(starterBonds(human.id())).containsExactly(1, 1, 1);
            stopProvider();
            harness.app.close();
            harness.app = null;
            startProvider();
            var offlineReplay = harness.request(origin,"PUT",path,harness.serviceToken,human.command(),null);
            assertThat(offlineReplay.statusCode()).isEqualTo(200);
            assertThat(harness.json(offlineReplay)).isEqualTo(harness.json(firstGrant.get()));
            drop.set(false);
            harness.restartPlayer();
            retry(human.id());
            assertThat(relayFailure.get()).isNull();
            assertThat(delivered.get()).isNotNull();
            assertThat(delivered.get().statusCode()).isEqualTo(200);
            assertThat(harness.json(delivered.get())).isEqualTo(harness.json(firstGrant.get()));
        } finally {
            relay.stop(0);
            harness.config.put("player.onboarding.collection-origin", origin);
            harness.restartPlayer();
        }
        var first = firstGrant.get();
        assertThat(first.statusCode()).as("Real Collection must implement the approved starter contract; HTTP body: %s",first.body()).isEqualTo(201);
        var receipt=it.unipi.monstertamers.playerservice.onboarding.OnboardingJson.mapper().readValue(first.body(),it.unipi.monstertamers.playerservice.onboarding.Onboarding.Receipt.class);
        it.unipi.monstertamers.playerservice.onboarding.Onboarding.verify(new it.unipi.monstertamers.playerservice.onboarding.Onboarding.Intent(human.id(),UUID.fromString(harness.jsonString(human.command(),"grantId")),
                it.unipi.monstertamers.playerservice.onboarding.Onboarding.RULES,it.unipi.monstertamers.playerservice.onboarding.Onboarding.POLICY),receipt);
        var again=harness.request(origin,"PUT",path,harness.serviceToken,human.command(),null);assertThat(again.statusCode()).isEqualTo(200);assertThat(harness.json(again)).isEqualTo(harness.json(first));
        assertThat(starterBonds(human.id())).containsExactly(1, 1, 1);
        assertReady(human);
        assertThat(receiptCount(human.id())).isEqualTo(1);
        String conflicting = human.command().replace(harness.jsonString(human.command(),"grantId"), UUID.randomUUID().toString());
        assertThat(harness.request(origin,"PUT",path,harness.serviceToken,conflicting,null).statusCode()).isEqualTo(409);
        assertThat(starterBonds(human.id())).containsExactly(1, 1, 1);
        assertThat(receiptCount(human.id())).isEqualTo(1);
    }
    void retry(UUID playerId) {
        harness.playerAdmin.update("""
                UPDATE player_service.starter_onboarding
                SET next_attempt_at = CASE WHEN player_id = ? THEN clock_timestamp() - interval '1 second'
                                           ELSE clock_timestamp() + interval '10 minutes' END
                WHERE receipt IS NULL
                """, playerId);
        assertThat(harness.app.getBean(OnboardingService.class).retryOne()).isTrue();
    }
    void assertReady(PlayerCollectionIntegrationTests.Human human) throws Exception {
        var state = harness.player("GET", "/api/v1/players/me/state", human.token(), null, null);
        assertThat(harness.json(state).path("onboardingStatus").asText()).isEqualTo("READY");
    }
    int receiptCount(UUID playerId) {
        return harness.collectionAdmin.queryForObject(
                "SELECT count(*) FROM collection_service.starter_grant_receipt WHERE player_id=?",
                Integer.class, playerId);
    }
    @Test void committedGrantSurvivesDatabaseRestart() throws Exception {
        String nativePgCtl = System.getProperty("collection.provider.pg-ctl");
        String nativeData = System.getProperty("collection.provider.pg-data");
        Assumptions.assumeTrue(harness.collectionDb != null || (nativePgCtl != null && nativeData != null),
                "Native restart requires the disposable PostgreSQL pg_ctl and data directory");
        var human = harness.provision();
        retry(human.id());
        assertReady(human);
        String path = "/internal/v1/players/" + human.id() + "/starter-grant";
        var before = harness.request(origin, "PUT", path, harness.serviceToken, human.command(), null);
        assertThat(before.statusCode()).isEqualTo(200);
        String startSql = "SELECT pg_postmaster_start_time()::text";
        String playerStarted = harness.playerAdmin.queryForObject(startSql, String.class);
        String collectionStarted = harness.collectionAdmin.queryForObject(startSql, String.class);
        stopProvider();
        harness.app.close();
        harness.app = null;
        if (harness.collectionDb != null) {
            for (var database : List.of(harness.playerDb, harness.collectionDb)) {
                database.getDockerClient().restartContainerCmd(database.getContainerId()).exec();
            }
            harness.config.put("spring.datasource.url",
                    PlayerCollectionIntegrationTests.refreshDatabase(harness.playerDb, harness.playerAdmin));
            launch.environment().put("COLLECTION_DB_URL", PlayerCollectionIntegrationTests.refreshDatabase(
                    harness.collectionDb, harness.collectionAdmin, harness.collectionRuntime));
        } else {
            Path data = Path.of(nativeData).toRealPath();
            assertThat(Path.of(harness.collectionAdmin.queryForObject("SHOW data_directory", String.class)).toRealPath())
                    .isEqualTo(data);
            assertThat(URI.create(harness.config.get("spring.datasource.url").toString().substring(5)).getPort())
                    .isEqualTo(URI.create(harness.collectionDbUrl.substring(5)).getPort());
            Process restart = new ProcessBuilder(nativePgCtl, "-D", data.toString(), "-w", "restart")
                    .redirectErrorStream(true).redirectOutput(temp.resolve("postgres-restart.log").toFile()).start();
            try {
                assertThat(restart.waitFor(60, TimeUnit.SECONDS)).isTrue();
                assertThat(restart.exitValue()).as("Native PostgreSQL restart").isZero();
            } finally {
                if (restart.isAlive()) restart.destroyForcibly();
            }
        }
        PlayerCollectionIntegrationTests.awaitDatabase(harness.playerAdmin);
        PlayerCollectionIntegrationTests.awaitDatabase(harness.collectionAdmin);
        assertThat(harness.playerAdmin.queryForObject(startSql, String.class)).isNotEqualTo(playerStarted);
        assertThat(harness.collectionAdmin.queryForObject(startSql, String.class)).isNotEqualTo(collectionStarted);
        startProvider();
        harness.restartPlayer();
        assertReady(human);
        var after = harness.request(origin, "PUT", path, harness.serviceToken, human.command(), null);
        assertThat(after.statusCode()).isEqualTo(200);
        assertThat(harness.json(after)).isEqualTo(harness.json(before));
        assertThat(starterBonds(human.id())).containsExactly(1, 1, 1);
        assertThat(receiptCount(human.id())).isEqualTo(1);
    }
    @Test void playerRejectsCollectionWithWrongConfiguredLeaf() throws Exception {
        var human = harness.provision();
        String pinKey = "player.onboarding.collection-certificate";
        harness.config.put(pinKey, harness.playerTls.certificate().toString());
        try {
            harness.restartPlayer();
            retry(human.id());
            harness.pending(human);
            assertThat(starterBonds(human.id())).isEmpty();
            assertThat(receiptCount(human.id())).isZero();
        } finally {
            harness.config.put(pinKey, harness.collectionTls.certificate().toString());
            harness.restartPlayer();
        }
        retry(human.id());
        assertReady(human);
        assertThat(receiptCount(human.id())).isEqualTo(1);
    }
    @Test void collectionRejectsTrustedReplacementPlayerLeaf() throws Exception {
        var human = harness.provision();
        String path = "/internal/v1/players/" + human.id() + "/starter-grant";
        try {
            usePlayerTls(alternatePlayerTls);
            var response = harness.request(origin, "PUT", path, harness.serviceToken, human.command(), null);
            org.assertj.core.api.SoftAssertions.assertSoftly(check -> {
                check.assertThat(response.statusCode()).as("Replacement leaf must fail the source TLS check").isEqualTo(503);
                check.assertThat(starterBonds(human.id())).as("No ownership with the replacement leaf").isEmpty();
                check.assertThat(receiptCount(human.id())).as("No receipt with the replacement leaf").isZero();
            });
        } finally {
            usePlayerTls(harness.playerTls);
        }
        retry(human.id());
        assertReady(human);
    }
    void usePlayerTls(OnboardingTlsFixture tls) {
        harness.config.put("server.ssl.key-store", tls.store().toUri().toString());
        harness.config.put("server.ssl.key-store-password", tls.password());
        harness.restartPlayer();
    }
    enum InvalidIssuerLeaf { TRUSTED_REPLACEMENT, EXPIRED, UNTRUSTED }

    @ParameterizedTest
    @EnumSource(InvalidIssuerLeaf.class)
    void collectionRejectsInvalidTokenIssuerLeaf(InvalidIssuerLeaf leaf) throws Exception {
        var human = harness.provision();
        String path = "/internal/v1/players/" + human.id() + "/starter-grant";
        var certificate = switch (leaf) {
            case TRUSTED_REPLACEMENT -> replacementIssuerTls;
            case EXPIRED -> expiredIssuerTls;
            case UNTRUSTED -> untrustedIssuerTls;
        };
        try {
            useTokenIssuerTls(certificate);
            int previousRequests = issuerRequests.get();
            var response = harness.request(origin, "PUT", path, harness.serviceToken, human.command(), null);
            org.assertj.core.api.SoftAssertions.assertSoftly(check -> {
                check.assertThat(response.statusCode()).as("Invalid issuer leaf must return retryable unavailability").isEqualTo(503);
                check.assertThat(harness.json(response).path("retryable").asBoolean()).isTrue();
                check.assertThat(issuerRequests.get()).as("No HTTP client credentials sent to the invalid issuer")
                        .isEqualTo(previousRequests);
                check.assertThat(starterBonds(human.id())).as("No ownership after issuer TLS rejection").isEmpty();
                check.assertThat(receiptCount(human.id())).as("No receipt after issuer TLS rejection").isZero();
            });
        } finally {
            useTokenIssuerTls(tokenIssuerTls);
        }
        retry(human.id());
        assertReady(human);
        assertThat(receiptCount(human.id())).isEqualTo(1);
    }
    @Test void starterGrantRequiresAnAuthenticatedAndScopedService() throws Exception {
        var human = harness.provision();
        String path = "/internal/v1/players/" + human.id() + "/starter-grant";
        var audiences = List.of("collection-service", "collection-service-internal");
        assertThat(harness.request(origin,"PUT",path,"invalid",human.command(),null).statusCode()).isEqualTo(401);
        for (String token : List.of(
                harness.token("another-player", "hollow-parley-web", audiences, "collection:starter-grant:write"),
                harness.token("player-account", "player-service", List.of("collection-service"), "collection:starter-grant:write"),
                harness.token("player-account", "player-service", audiences, "player:onboarding:read"),
                harness.token("other-account", "player-service", audiences, "collection:starter-grant:write"))) {
            assertThat(harness.request(origin,"PUT",path,token,human.command(),null).statusCode()).isEqualTo(403);
        }
        assertThat(starterBonds(human.id())).isEmpty();
        assertThat(receiptCount(human.id())).isZero();
    }
    @Test void concurrentFirstGrantsCommitOneReceipt() throws Exception {
        var human = harness.provision();
        String path = "/internal/v1/players/" + human.id() + "/starter-grant";
        List<HttpResponse<String>> responses = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(4)) {
            var start = new CountDownLatch(1);
            List<Future<HttpResponse<String>>> calls = new ArrayList<>();
            for (int i = 0; i < 4; i++) calls.add(pool.submit(() -> {
                start.await();
                return harness.request(origin, "PUT", path, harness.serviceToken, human.command(), null);
            }));
            start.countDown();
            for (var call : calls) responses.add(call.get(30, TimeUnit.SECONDS));
        }
        assertThat(responses).allSatisfy(response -> assertThat(response.statusCode()).isIn(200, 201));
        assertThat(responses.stream().filter(response -> response.statusCode() == 201).count()).isEqualTo(1);
        assertThat(responses.stream().map(harness::json).distinct().count()).isEqualTo(1);
        assertThat(starterBonds(human.id())).containsExactly(1, 1, 1);
        assertThat(receiptCount(human.id())).isEqualTo(1);
    }
    @Test void insertFailureRollsBackReceiptAndOwnership() throws Exception {
        var human = harness.provision();
        String path = "/internal/v1/players/" + human.id() + "/starter-grant";
        UUID species = harness.collectionAdmin.queryForObject(
                "SELECT id FROM collection_service.species WHERE name='Quillwick'", UUID.class);
        harness.collectionAdmin.execute("""
                ALTER TABLE collection_service.owned_monster ADD CONSTRAINT acceptance_reject_one_starter
                CHECK (player_id <> '%s' OR species_id <> '%s')
                """.formatted(human.id(), species));
        try {
            var failed = harness.request(origin, "PUT", path, harness.serviceToken, human.command(), null);
            assertThat(failed.statusCode()).isBetween(400, 599);
            assertThat(starterBonds(human.id())).isEmpty();
            assertThat(harness.collectionAdmin.queryForObject(
                    "SELECT count(*) FROM collection_service.starter_grant_receipt WHERE player_id=?",
                    Integer.class, human.id())).isZero();
        } finally {
            harness.collectionAdmin.execute(
                    "ALTER TABLE collection_service.owned_monster DROP CONSTRAINT acceptance_reject_one_starter");
        }
        assertThat(harness.request(origin, "PUT", path, harness.serviceToken, human.command(), null).statusCode())
                .isEqualTo(201);
        assertThat(starterBonds(human.id())).containsExactly(1, 1, 1);
    }
    @Test void missingSourceIsForbiddenAndMismatchedSourceCannotAllocate() throws Exception {
        var alice = harness.provision();
        var bob = harness.provision();
        UUID absent = UUID.randomUUID();
        var missing = harness.request(origin, "PUT", "/internal/v1/players/" + absent + "/starter-grant",
                harness.serviceToken, alice.command(), null);
        var mismatch = harness.request(origin, "PUT", "/internal/v1/players/" + bob.id() + "/starter-grant",
                harness.serviceToken, alice.command(), null);
        assertThat(starterBonds(absent)).isEmpty();
        assertThat(starterBonds(bob.id())).isEmpty();
        assertThat(receiptCount(absent)).isZero();
        assertThat(receiptCount(bob.id())).isZero();
        assertThat(mismatch.statusCode()).as("Mismatched grant binding: %s", mismatch.body()).isEqualTo(409);
        assertThat(missing.statusCode()).as("Missing authoritative Player context: %s", missing.body()).isEqualTo(403);
    }
    List<Integer> starterBonds(UUID playerId) {
        return harness.collectionAdmin.queryForList(
                "SELECT bond FROM collection_service.owned_monster WHERE player_id=?", Integer.class, playerId);
    }
    @Test void authenticatedCatalogueIncludesTheThreeApprovedStarters() throws Exception {
        String user=harness.token("catalogue-reader","hollow-parley-web",List.of("collection-service"),null);
        var response=harness.request(origin,"GET","/api/v1/species?limit=100",user,null,null);
        assertThat(response.statusCode()).isEqualTo(200);
        var names=new HashSet<String>();for(var item:harness.json(response).path("items"))names.add(item.path("name").asText());
        assertThat(names).contains("Mossgrum","Quillwick","Glimmoth");
    }
    @Test void ordinaryPlayerCannotCallLegacyInternalGrantRoute() throws Exception {
        var human=harness.provision();
        // Use an ordinary token with the Collection audience, without any internal permission.
        String user=harness.token("attacker","hollow-parley-web",List.of("collection-service"),null);
        var species=harness.collectionAdmin.queryForList("SELECT id FROM collection_service.species ORDER BY name LIMIT 1",UUID.class);
        assertThat(species).hasSize(1);
        String body=it.unipi.monstertamers.playerservice.onboarding.OnboardingJson.mapper().writeValueAsString(Map.of("speciesId",species.getFirst(),"sourceReference","integration-unauthorized-"+UUID.randomUUID()));
        var result=harness.request(origin,"POST","/api/v1/internal/players/"+human.id()+"/monsters",user,body,null);
        assertThat(result.statusCode()).as("An ordinary user must never grant to an arbitrary canonical player UUID").isIn(401,403,404);
        assertThat(harness.collectionAdmin.queryForObject("SELECT count(*) FROM collection_service.owned_monster WHERE player_id=?",Integer.class,human.id())).isZero();
    }
    @AfterAll void stop() throws Exception {
        if (tokenIssuer != null) tokenIssuer.stop(0);
        stopProvider();
        if(temp!=null && Files.exists(temp.resolve("provider.log"))){
            Path reports=Path.of("target","surefire-reports");Files.createDirectories(reports);
            Files.copy(temp.resolve("provider.log"),reports.resolve("collection-provider-runtime.log"),StandardCopyOption.REPLACE_EXISTING);
        }
        harness.stop();
        if(temp!=null && Files.exists(temp))try(var paths=Files.walk(temp)){for(var p:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}
    }
}
