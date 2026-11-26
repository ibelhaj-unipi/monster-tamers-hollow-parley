package it.unipi.monstertamers.playerservice;

import static org.assertj.core.api.Assertions.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import com.sun.net.httpserver.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import it.unipi.monstertamers.playerservice.onboarding.*;
import static it.unipi.monstertamers.playerservice.onboarding.Onboarding.*;

class CollectionStarterHttpsTests {
    @TempDir static Path temp;
    static OnboardingTlsFixture tls,other,wrongHost,expired;
    HttpsServer server;
    ExecutorService executor;
    final Intent intent=new Intent(UUID.randomUUID(),UUID.randomUUID(),RULES,POLICY);
    final AtomicInteger calls=new AtomicInteger();
    final AtomicReference<String> auth=new AtomicReference<>(),path=new AtomicReference<>(),body=new AtomicReference<>();
    final AtomicReference<CountDownLatch> stalled=new AtomicReference<>();
    int status=201;String response;String location;
    Path token;
    @BeforeAll static void certificates() throws Exception {
        tls=OnboardingTlsFixture.create(temp,"valid","dns:localhost,ip:127.0.0.1");
        other=OnboardingTlsFixture.create(temp,"other","dns:localhost,ip:127.0.0.1");
        wrongHost=OnboardingTlsFixture.create(temp,"wronghost","dns:wrong.example");
        expired=OnboardingTlsFixture.create(temp,"expired","dns:localhost,ip:127.0.0.1","-startdate","-2d");
    }
    @BeforeEach void start() throws Exception {
        token=temp.resolve("token");Files.writeString(token,"service-token");
        response=OnboardingJson.mapper().writeValueAsString(PlayerOnboardingPersistenceTests.receipt(intent));
        serve(tls);
    }
    void serve(OnboardingTlsFixture fixture) throws Exception {
        if(server!=null)server.stop(0);if(executor!=null)executor.shutdownNow();
        server=HttpsServer.create(new InetSocketAddress("127.0.0.1",0),0);server.setHttpsConfigurator(new HttpsConfigurator(fixture.context()));
        executor=Executors.newCachedThreadPool();server.setExecutor(executor);
        server.createContext("/",e->{
            calls.incrementAndGet();auth.set(e.getRequestHeaders().getFirst("Authorization"));path.set(e.getRequestURI().getPath());
            body.set(new String(e.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            e.getResponseHeaders().set("Content-Type","application/json");if(location!=null)e.getResponseHeaders().set("Location",location);
            if(stalled.get()!=null){
                e.sendResponseHeaders(200,10);try{stalled.get().await(18,TimeUnit.SECONDS);}catch(InterruptedException error){Thread.currentThread().interrupt();}finally{e.close();}return;
            }
            byte[] bytes=response.getBytes(StandardCharsets.UTF_8);e.sendResponseHeaders(status,bytes.length);try(var out=e.getResponseBody()){out.write(bytes);}
        });server.start();
    }
    @AfterEach void stop(){var latch=stalled.get();if(latch!=null)latch.countDown();if(server!=null)server.stop(0);if(executor!=null)executor.shutdownNow();}
    URI origin(){return URI.create("https://127.0.0.1:"+server.getAddress().getPort());}
    CollectionStarterClient client(URI origin,Path cert){return new CollectionStarterClient(new OnboardingSettings("internal","web","collection","subject",origin,token,cert));}
    @Test void authenticatesPinnedGrantWithOnlyServerOwnedIntentAndReloadsCredential() throws Exception {
        var client=client(origin(),tls.certificate());var first=client.grant(intent);
        assertThat(first.playerId()).isEqualTo(intent.playerId());assertThat(auth.get()).isEqualTo("Bearer service-token");
        assertThat(path.get()).isEqualTo("/internal/v1/players/"+intent.playerId()+"/starter-grant");
        assertThat(OnboardingJson.mapper().readTree(body.get()).size()).isEqualTo(3);assertThat(body.get()).doesNotContain("species");
        var firstRequest = OnboardingJson.mapper().readTree(body.get());
        Path replacement = Files.writeString(temp.resolve("token-next"), "refreshed-token");
        Files.move(replacement, token, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);

        status = 200;
        assertThat(client.grant(intent)).isEqualTo(first);
        assertThat(OnboardingJson.mapper().readTree(body.get())).isEqualTo(firstRequest);
        assertThat(auth.get()).isEqualTo("Bearer refreshed-token");
    }
    @Test void rejectsUnsafeOriginsMissingPinsAndExpiredAnchors() {
        for(String origin:List.of("http://127.0.0.1","https://user@localhost","https://localhost/other","https://localhost?query=1","https://localhost#fragment"))
            assertThatThrownBy(()->client(URI.create(origin),tls.certificate())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->client(origin(),null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->client(origin(),expired.certificate())).isInstanceOf(IllegalArgumentException.class);
        assertThat(calls).hasValue(0);
    }
    @Test void rejectsUnpinnedCertificateAndWrongHost() throws Exception {
        assertThatThrownBy(()->client(origin(),other.certificate()).grant(intent)).isInstanceOf(OnboardingException.class);
        assertThat(calls).hasValue(0);serve(wrongHost);
        assertThatThrownBy(()->client(origin(),wrongHost.certificate()).grant(intent)).isInstanceOf(OnboardingException.class);
        assertThat(calls).hasValue(0);
    }
    @Test void doesNotFollowRedirectsOrAcceptProviderErrors() {
        var client=client(origin(),tls.certificate());location=origin()+"/redirect";
        for(int s:List.of(302,401,403,404,409,500,503)){
            status=s;assertThatThrownBy(()->client.grant(intent)).isInstanceOf(OnboardingException.class);
        }
        assertThat(calls).hasValue(7);
    }
    @Test void invalidMissingAndOversizedCredentialsNeverLeaveClient() throws Exception {
        var client=client(origin(),tls.certificate());
        for(String text:List.of("","first\nsecond","x".repeat(8193))){Files.writeString(token,text);assertThatThrownBy(()->client.grant(intent)).isInstanceOf(OnboardingException.class);}
        Files.delete(token);assertThatThrownBy(()->client.grant(intent)).isInstanceOf(OnboardingException.class);assertThat(calls).hasValue(0);
    }
    @Test void rejectsMalformedUnknownDuplicateOversizedAndCoercedReceipts() {
        var client=client(origin(),tls.certificate());String valid=response;
        for(String invalid:List.of("{","null"," ".repeat(65537),valid.substring(0,valid.length()-1)+",\"extra\":true}",
                valid.substring(0,valid.length()-1)+",\"collectionVersion\":\"v\"}",valid.replace("\"initialBond\":1","\"initialBond\":1.5"),
                valid.replace("\"initialBond\":1","\"initialBond\":\"1\""),valid.replace("Mossgrum","Cragmaw"),valid.replace(intent.playerId().toString(),UUID.randomUUID().toString()))) {
            response=invalid;assertThatThrownBy(()->client.grant(intent)).isInstanceOf(OnboardingException.class);
        }
    }
    @Test @Timeout(20) void stalledBodyHasBoundedFailure() {
        stalled.set(new CountDownLatch(1));var client=client(origin(),tls.certificate());
        org.junit.jupiter.api.Assertions.assertTimeout(java.time.Duration.ofSeconds(15),()->assertThatThrownBy(()->client.grant(intent)).isInstanceOf(OnboardingException.class));
    }
    @Test void unconfiguredProviderFailsClosed() {
        var client=new CollectionStarterClient(new OnboardingSettings("internal","web","collection","subject",null,null,null));
        assertThatThrownBy(()->client.grant(intent)).isInstanceOf(OnboardingException.class);
    }
}
