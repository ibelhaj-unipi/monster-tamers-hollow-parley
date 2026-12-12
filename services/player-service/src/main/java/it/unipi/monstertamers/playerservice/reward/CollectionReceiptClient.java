package it.unipi.monstertamers.playerservice.reward;

import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import it.unipi.monstertamers.playerservice.security.PinnedHttpsClient;
import org.springframework.stereotype.Component;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

@Component
public class CollectionReceiptClient {
    private static final int MAX_RECEIPT_BYTES = 65536;
    private final RewardSettings settings;
    private final HttpClient client;
    private final JsonMapper json;

    public CollectionReceiptClient(RewardSettings settings) {
        this.settings = settings;
        var origin = settings.collectionOrigin();
        if (origin != null && (!"https".equals(origin.getScheme()) || origin.getHost() == null
                || origin.getUserInfo() != null || origin.getQuery() != null || origin.getFragment() != null
                || !(origin.getPath().isEmpty() || origin.getPath().equals("/"))
                || settings.collectionTokenFile() == null || settings.collectionCertificate() == null)) {
            throw new IllegalArgumentException("Collection receipts require an HTTPS origin, service credential and pinned certificate");
        }
        this.client = origin == null ? null : PinnedHttpsClient.create(settings.collectionCertificate());
        this.json = JsonMapper.builder().disable(tools.jackson.databind.MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .withCoercionConfig(tools.jackson.databind.type.LogicalType.Textual, c -> c
                    .setCoercion(tools.jackson.databind.cfg.CoercionInputShape.Integer, tools.jackson.databind.cfg.CoercionAction.Fail)
                    .setCoercion(tools.jackson.databind.cfg.CoercionInputShape.Float, tools.jackson.databind.cfg.CoercionAction.Fail)
                    .setCoercion(tools.jackson.databind.cfg.CoercionInputShape.Boolean, tools.jackson.databind.cfg.CoercionAction.Fail)).enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
    }

    public CollectionReceipt fetch(UUID encounterId) {
        var origin = settings.collectionOrigin();
        if (client == null) {
            throw new RewardException(503, "DEPENDENCY_UNAVAILABLE", true);
        }
        CompletableFuture<HttpResponse<byte[]>> pending = null;
        try {
            byte[] credential;
            try (var input = Files.newInputStream(settings.collectionTokenFile())) { credential = input.readNBytes(8193); }
            String token = new String(credential, StandardCharsets.UTF_8).trim();
            if (credential.length > 8192 || token.isEmpty() || token.contains("\r") || token.contains("\n")) {
                throw new RewardException(503, "DEPENDENCY_UNAVAILABLE", true);
            }
            var request = HttpRequest.newBuilder(origin.resolve("/internal/v1/encounter-captures/" + encounterId))
                    .timeout(Duration.ofSeconds(10)).header("Authorization", "Bearer " + token)
                    .header("Accept", "application/json").GET().build();
            pending = client.sendAsync(request, info -> new LimitedBody());
            var response = pending.get(10, TimeUnit.SECONDS);
            if (response.statusCode() != 200) throw new RewardException(503, "DEPENDENCY_UNAVAILABLE", true);
            return json.readValue(response.body(), CollectionReceipt.class);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new RewardException(503, "DEPENDENCY_UNAVAILABLE", true);
        } catch (IOException | IllegalArgumentException | tools.jackson.core.JacksonException
                | ExecutionException | TimeoutException error) {
            throw new RewardException(503, "DEPENDENCY_UNAVAILABLE", true);
        } finally {
            if (pending != null && !pending.isDone()) pending.cancel(true);
        }
    }

    private static final class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private Flow.Subscription subscription;
        @Override public CompletionStage<byte[]> getBody() { return result; }
        @Override public void onSubscribe(Flow.Subscription value) { subscription = value; value.request(1); }
        @Override public void onNext(List<ByteBuffer> chunks) {
            for (ByteBuffer chunk : chunks) {
                if (bytes.size() + chunk.remaining() > MAX_RECEIPT_BYTES) {
                    subscription.cancel();
                    result.completeExceptionally(new IOException("Receipt size limit exceeded"));
                    return;
                }
                byte[] part = new byte[chunk.remaining()];
                chunk.get(part); bytes.writeBytes(part);
            }
            subscription.request(1);
        }
        @Override public void onError(Throwable error) { result.completeExceptionally(error); }
        @Override public void onComplete() { result.complete(bytes.toByteArray()); }
    }
}
