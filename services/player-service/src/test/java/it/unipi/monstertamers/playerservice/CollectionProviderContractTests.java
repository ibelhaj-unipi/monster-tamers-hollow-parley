package it.unipi.monstertamers.playerservice;

import static org.assertj.core.api.Assertions.*;
import java.net.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/** Acceptance checks against an external, unmodified Collection artifact; failures are not mock successes. */
@EnabledIfSystemProperty(named="collection.provider.contract",matches="true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CollectionProviderContractTests {
    final PlayerCollectionIntegrationTests harness=new PlayerCollectionIntegrationTests();
    Process provider;
    String origin;
    Path temp;
    @BeforeAll void start() throws Exception {
        String configured=System.getProperty("collection.provider.jar");
        assertThat(configured).as("Set -Dcollection.provider.jar to the reviewed Collection boot jar").isNotBlank();
        Path jar=Path.of(configured).toAbsolutePath();assertThat(jar).isRegularFile();
        temp=Files.createTempDirectory("collection-provider-contract-");harness.temp=temp;harness.start();
        String migrationPassword=UUID.randomUUID().toString(),runtimePassword=UUID.randomUUID().toString();
        var admin=harness.collectionAdmin;
        admin.execute("CREATE ROLE collection_migrator LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD '"+migrationPassword+"'");
        admin.execute("CREATE ROLE collection_runtime LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD '"+runtimePassword+"'");
        admin.execute("GRANT CONNECT ON DATABASE collection_db TO collection_migrator,collection_runtime");
        admin.execute("CREATE SCHEMA collection_service AUTHORIZATION collection_migrator");
        Map<String,String> env=new HashMap<>();
        env.put("COLLECTION_DB_URL",harness.collectionDb.getJdbcUrl());env.put("COLLECTION_DB_MIGRATION_USER","collection_migrator");
        env.put("COLLECTION_DB_MIGRATION_PASSWORD",migrationPassword);env.put("COLLECTION_DB_RUNTIME_USER","collection_runtime");env.put("COLLECTION_DB_RUNTIME_PASSWORD",runtimePassword);
        env.put("COLLECTION_OIDC_ISSUER",harness.issuer);env.put("COLLECTION_OIDC_JWK_SET_URI",harness.issuer+"/jwks");env.put("COLLECTION_OIDC_AUDIENCE","collection-service");
        var migration=new ProcessBuilder(java(),"-Dloader.main=it.unipi.monstertamers.collectionservice.CollectionMigrationCommand","-cp",jar.toString(),"org.springframework.boot.loader.launch.PropertiesLauncher");
        migration.environment().putAll(env);var job=migration.redirectErrorStream(true).redirectOutput(temp.resolve("migration.log").toFile()).start();
        try{assertThat(job.waitFor(60,TimeUnit.SECONDS)).isTrue();assertThat(job.exitValue()).as("Collection migration: %s",temp.resolve("migration.log")).isZero();}
        finally{if(job.isAlive())job.destroyForcibly();}
        int port;try(var socket=new ServerSocket(0,0,InetAddress.getByName("127.0.0.1"))){port=socket.getLocalPort();}
        origin="https://127.0.0.1:"+port;
        var trust=java.security.KeyStore.getInstance("PKCS12");trust.load(null,null);
        try(var in=Files.newInputStream(harness.playerTls.certificate())){
            trust.setCertificateEntry("test-identity",java.security.cert.CertificateFactory.getInstance("X.509").generateCertificate(in));
        }
        Path trustFile=temp.resolve("identity-trust.p12");String trustPassword=UUID.randomUUID().toString();
        try(var out=Files.newOutputStream(trustFile)){trust.store(out,trustPassword.toCharArray());}
        var providerKeys=java.security.KeyStore.getInstance("PKCS12");
        try(var in=Files.newInputStream(harness.collectionTls.store())){providerKeys.load(in,harness.collectionTls.password().toCharArray());}
        var providerKey=providerKeys.getKey(providerKeys.aliases().nextElement(),harness.collectionTls.password().toCharArray());
        Path providerKeyFile=temp.resolve("provider-key.pem");
        Files.writeString(providerKeyFile,"-----BEGIN PRIVATE KEY-----\n"+java.util.Base64.getMimeEncoder(64,new byte[]{10}).encodeToString(providerKey.getEncoded())+"\n-----END PRIVATE KEY-----\n");
        var launch=new ProcessBuilder(java(),"-Djavax.net.ssl.trustStore="+trustFile,"-Djavax.net.ssl.trustStorePassword="+trustPassword,
                "-Djavax.net.ssl.trustStoreType=PKCS12","-jar",jar.toString(),"--server.address=127.0.0.1","--server.port="+port,
                "--server.ssl.enabled=true","--server.ssl.certificate="+harness.collectionTls.certificate(),"--server.ssl.certificate-private-key="+providerKeyFile);
        launch.environment().putAll(env);provider=launch.redirectErrorStream(true).redirectOutput(temp.resolve("provider.log").toFile()).start();
        long deadline=System.nanoTime()+Duration.ofSeconds(60).toNanos();
        while(true){
            if(!provider.isAlive())throw new IllegalStateException("Collection exited: "+Files.readString(temp.resolve("provider.log")));
            try{if(harness.request(origin,"GET","/api/v1/health",null,null,null).statusCode()==200)break;}
            catch(java.io.IOException starting){if(System.nanoTime()>deadline)throw starting;}
            if(System.nanoTime()>deadline)throw new IllegalStateException("Collection HTTPS did not become healthy");Thread.sleep(100);
        }
    }
    String java(){return Path.of(System.getProperty("java.home"),"bin","java").toString();}
    @Test void approvedCanonicalGrantReturnsVerifiableImmutableReceipt() throws Exception {
        var human=harness.provision();String path="/internal/v1/players/"+human.id()+"/starter-grant";
        var first=harness.request(origin,"PUT",path,harness.serviceToken,human.command(),null);
        assertThat(first.statusCode()).as("Real Collection must implement the approved starter contract; HTTP body: %s",first.body()).isEqualTo(201);
        var receipt=it.unipi.monstertamers.playerservice.onboarding.OnboardingJson.mapper().readValue(first.body(),it.unipi.monstertamers.playerservice.onboarding.Onboarding.Receipt.class);
        it.unipi.monstertamers.playerservice.onboarding.Onboarding.verify(new it.unipi.monstertamers.playerservice.onboarding.Onboarding.Intent(human.id(),UUID.fromString(harness.jsonString(human.command(),"grantId")),
                it.unipi.monstertamers.playerservice.onboarding.Onboarding.RULES,it.unipi.monstertamers.playerservice.onboarding.Onboarding.POLICY),receipt);
        var again=harness.request(origin,"PUT",path,harness.serviceToken,human.command(),null);assertThat(again.statusCode()).isEqualTo(200);assertThat(harness.json(again)).isEqualTo(harness.json(first));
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
        if(provider!=null){provider.destroy();if(!provider.waitFor(10,TimeUnit.SECONDS))provider.destroyForcibly();}
        if(temp!=null && Files.exists(temp.resolve("provider.log"))){
            Path reports=Path.of("target","surefire-reports");Files.createDirectories(reports);
            Files.copy(temp.resolve("provider.log"),reports.resolve("collection-provider-runtime.log"),StandardCopyOption.REPLACE_EXISTING);
        }
        harness.stop();
        if(temp!=null && Files.exists(temp))try(var paths=Files.walk(temp)){for(var p:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}
    }
}
