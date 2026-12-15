package it.unipi.monstertamers.encounterservice.client;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class DelegationBoundedHttp {
    private DelegationBoundedHttp() { }
    static HttpResponse<byte[]> send(HttpClient client, HttpRequest request, Duration timeout, int limit)
            throws InterruptedException, ExecutionException, TimeoutException {
        var pending = client.sendAsync(request, ignored -> new LimitedBody(limit));
        try { return pending.get(timeout.toMillis(), TimeUnit.MILLISECONDS); }
        catch (InterruptedException | TimeoutException failure) { pending.cancel(true); throw failure; }
    }

    private static final class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final int limit;
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final CompletableFuture<byte[]> body = new CompletableFuture<>();
        private Flow.Subscription subscription;
        LimitedBody(int limit) { if (limit < 1) throw new IllegalArgumentException(); this.limit = limit; }
        public CompletionStage<byte[]> getBody() { return body.minimalCompletionStage(); }
        public void onSubscribe(Flow.Subscription value) {
            if (subscription != null) { value.cancel(); return; }
            subscription = value; value.request(1);
        }
        public void onNext(List<ByteBuffer> buffers) {
            Flow.Subscription current = subscription;
            if (current == null) { body.completeExceptionally(new IllegalStateException("No subscription")); return; }
            if (body.isDone()) { current.cancel(); return; }
            for (ByteBuffer buffer : buffers) {
                if (buffer.remaining() > limit - bytes.size()) {
                    current.cancel(); body.completeExceptionally(new IOException("Source response exceeded limit")); return;
                }
                byte[] chunk = new byte[buffer.remaining()]; buffer.get(chunk); bytes.writeBytes(chunk);
            }
            current.request(1);
        }
        public void onError(Throwable failure) { body.completeExceptionally(failure); }
        public void onComplete() { body.complete(bytes.toByteArray()); }
    }
}
