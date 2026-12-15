package it.unipi.monstertamers.playerservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.time.Duration;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.ssl.SSLContext;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import it.unipi.monstertamers.playerservice.reward.CollectionReceipt;
import it.unipi.monstertamers.playerservice.reward.CollectionReceiptClient;
import it.unipi.monstertamers.playerservice.reward.RewardException;
import it.unipi.monstertamers.playerservice.reward.RewardSettings;
import tools.jackson.databind.ObjectMapper;

class CollectionReceiptHttpsTests {
    private static Path temporary;
    private static Path token;
    private static Path certificate;
    private static SSLContext previous;
    private static SSLContext trusted;
    private static HttpsServer server;
    private static java.util.concurrent.ExecutorService executor;
    private static final AtomicReference<Response> response = new AtomicReference<>();
    private static final AtomicReference<String> authorization = new AtomicReference<>();
    private static final AtomicReference<String> requestedPath = new AtomicReference<>();
    private static final AtomicInteger calls = new AtomicInteger();
    private static final AtomicReference<CountDownLatch> stalled = new AtomicReference<>();

    @BeforeAll
    static void start() throws Exception {
        temporary = Files.createTempDirectory("collection-https-");
        secureTemporaryDirectory(temporary);
        token = temporary.resolve("token");
        var fixture = OnboardingTlsFixture.create(temporary, "tls", "dns:localhost,ip:127.0.0.1");
        certificate = fixture.certificate();
        trusted = fixture.context();
        previous = SSLContext.getDefault(); SSLContext.setDefault(trusted);
        server = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(trusted)); executor = Executors.newCachedThreadPool(); server.setExecutor(executor);
        server.createContext("/internal/v1/encounter-captures/", exchange -> {
            calls.incrementAndGet(); authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            requestedPath.set(exchange.getRequestURI().getPath()); Response r = response.get();
            if (r.location() != null) exchange.getResponseHeaders().set("Location", r.location());
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            if (r.stall()) {
                exchange.sendResponseHeaders(200, 10);
                var latch = new CountDownLatch(1); stalled.set(latch);
                try { latch.await(18, TimeUnit.SECONDS); } catch (InterruptedException error) { Thread.currentThread().interrupt(); }
                finally { exchange.close(); }
                return;
            }
            byte[] bytes = r.body().getBytes(StandardCharsets.UTF_8); exchange.sendResponseHeaders(r.status(), bytes.length);
            try (var output = exchange.getResponseBody()) { output.write(bytes); }
        });
        server.start();
    }

    private static void secureTemporaryDirectory(Path directory) throws Exception {
        if (Files.getFileAttributeView(directory, PosixFileAttributeView.class) != null) {
            Files.setPosixFilePermissions(directory, java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
            return;
        }
        var aclView = Files.getFileAttributeView(directory, AclFileAttributeView.class);
        if (aclView == null) throw new UnsupportedOperationException("No supported ACL view for the temporary TLS directory");
        var owner = Files.getOwner(directory);
        var ownerOnly = AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(owner)
                .setPermissions(EnumSet.allOf(AclEntryPermission.class))
                .build();
        aclView.setAcl(List.of(ownerOnly));
    }

    @BeforeEach
    void reset() throws Exception { Files.writeString(token, "fixture-service-token"); calls.set(0); stalled.set(null); SSLContext.setDefault(trusted); }
    @AfterEach
    void release() { var latch = stalled.get(); if (latch != null) latch.countDown(); SSLContext.setDefault(trusted); }
    @AfterAll
    static void stop() throws Exception {
        if (previous != null) SSLContext.setDefault(previous);
        if (server != null) server.stop(0);
        if (executor != null) executor.shutdownNow();
        if (temporary != null) try (var paths = Files.walk(temporary)) {
            for (var path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }

    @Test
    void fetchUsesConfiguredHttpsOriginAndServiceCredential() throws Exception {
        UUID encounter = UUID.randomUUID(); var receipt = receipt(encounter);
        response.set(new Response(200, new ObjectMapper().writeValueAsString(receipt), null, false));
        assertThat(client(origin()).fetch(encounter)).isEqualTo(receipt);
        assertThat(authorization.get()).isEqualTo("Bearer fixture-service-token");
        assertThat(requestedPath.get()).isEqualTo("/internal/v1/encounter-captures/" + encounter);
    }

    @Test
    void rejectsHttpAndCallerControlledOriginPaths() {
        for (String value : new String[]{"http://127.0.0.1:1", origin() + "/other", origin() + "?url=https://other", "https://user@127.0.0.1"})
            assertThatThrownBy(() -> client(URI.create(value))).isInstanceOf(IllegalArgumentException.class);
        assertThat(calls.get()).isZero();
    }

    @Test
    void doesNotFollowCollectionRedirects() {
        response.set(new Response(302, "{}", origin() + "/internal/v1/encounter-captures/redirect", false));
        unavailable(() -> client(origin()).fetch(UUID.randomUUID())); assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void rejectsUnexpectedTlsLeafEvenWhenJvmTrustsIt() throws Exception {
        var other = OnboardingTlsFixture.create(temporary, "other", "dns:localhost,ip:127.0.0.1");
        response.set(new Response(200, "{}", null, false));
        unavailable(() -> client(origin(), other.certificate()).fetch(UUID.randomUUID()));
        assertThat(calls.get()).isZero();
    }

    @Test
    void rejectsMissingUnreadableAndExpiredPinsAtConstruction() throws Exception {
        var expired = OnboardingTlsFixture.create(temporary, "expired", "dns:localhost,ip:127.0.0.1", "-startdate", "-3d");
        for (Path pin : new Path[]{null, temporary.resolve("missing.pem"), expired.certificate()}) {
            assertThatThrownBy(() -> client(origin(), pin)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(calls.get()).isZero();
    }

    @Test
    void disabledReceiptClientFailsWithoutCallingCollection() {
        unavailable(() -> client(null, null).fetch(UUID.randomUUID()));
        assertThat(calls.get()).isZero();
    }

    @Test
    void missingAndDeniedCollectionReceiptsRemainRetryable() {
        for (int status : new int[]{401, 403, 404, 500}) {
            response.set(new Response(status, "{}", null, false)); unavailable(() -> client(origin()).fetch(UUID.randomUUID()));
        }
    }

    @Test
    void rejectsMalformedDuplicateUnknownAndOversizedPayloads() throws Exception {
        String valid = new ObjectMapper().writeValueAsString(receipt(UUID.randomUUID()));
        for (String body : new String[]{"{", "{\"tier\":1,\"tier\":2}", valid.substring(0, valid.length()-1) + ",\"untrusted\":true}",
                valid.replace("\"bondAfter\":1", "\"bondAfter\":1.5"), valid.replace("\"bondAfter\":1", "\"bondAfter\":\"1\""),
                valid.replace("\"standingAmount\":\"0\"", "\"standingAmount\":0"), " ".repeat(65537)}) {
            response.set(new Response(200, body, null, false)); unavailable(() -> client(origin()).fetch(UUID.randomUUID()));
        }
    }

    @Test
    void missingAndInvalidServiceCredentialsFailClosed() throws Exception {
        Files.delete(token); unavailable(() -> client(origin()).fetch(UUID.randomUUID()));
        Files.writeString(token, "\n"); unavailable(() -> client(origin()).fetch(UUID.randomUUID()));
        Files.writeString(token, "first\nsecond"); unavailable(() -> client(origin()).fetch(UUID.randomUUID()));
        assertThat(calls.get()).isZero();
    }

    @Test
    @Timeout(20)
    void stalledResponseBodyHasBoundedFailure() {
        response.set(new Response(200, "", null, true));
        org.junit.jupiter.api.Assertions.assertTimeout(Duration.ofSeconds(15), () -> unavailable(() -> client(origin()).fetch(UUID.randomUUID())));
    }

    private static CollectionReceipt receipt(UUID encounter) {
        return new CollectionReceipt(UUID.randomUUID(), UUID.randomUUID(), encounter, "1", "result", "rules", "policy", "ACCORD", 1,
                UUID.randomUUID(), "NEW_SPECIES", null, 1,
                new CollectionReceipt.BonusEntitlement(UUID.randomUUID(), "NONE", "0"), "collection", "2026-11-10T00:00:00Z");
    }
    private static CollectionReceiptClient client(URI origin) { return client(origin, certificate); }
    private static CollectionReceiptClient client(URI origin, Path pin) {
        return new CollectionReceiptClient(new RewardSettings("rules", "policy", "internal", "encounter", "subject", origin, token, pin));
    }
    private static URI origin() { return URI.create("https://127.0.0.1:" + server.getAddress().getPort()); }
    private static void unavailable(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(RewardException.class, error -> {
            assertThat(error.status()).isEqualTo(503); assertThat(error.code()).isEqualTo("DEPENDENCY_UNAVAILABLE"); assertThat(error.retryable()).isTrue();
        });
    }
    private record Response(int status, String body, String location, boolean stall) { }
}
