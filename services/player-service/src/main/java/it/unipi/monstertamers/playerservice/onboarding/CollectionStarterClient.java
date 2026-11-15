package it.unipi.monstertamers.playerservice.onboarding;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509ExtendedTrustManager;
import org.springframework.stereotype.Component;
import static it.unipi.monstertamers.playerservice.onboarding.Onboarding.*;

@Component
public class CollectionStarterClient {
    private final OnboardingSettings settings;
    private final HttpClient client;
    public CollectionStarterClient(OnboardingSettings settings) {
        this.settings=settings;
        if(settings.collectionOrigin()==null) { client=null; return; }
        var origin=settings.collectionOrigin();
        if(!"https".equals(origin.getScheme()) || origin.getHost()==null || origin.getUserInfo()!=null
                || origin.getQuery()!=null || origin.getFragment()!=null
                || !(origin.getPath().isEmpty() || origin.getPath().equals("/"))
                || settings.collectionTokenFile()==null || settings.collectionCertificate()==null)
            throw new IllegalArgumentException("Collection requires an HTTPS origin, service credential and pinned certificate");
        try {
            X509Certificate pin;
            try(var input=Files.newInputStream(settings.collectionCertificate())) {
                var certificates=CertificateFactory.getInstance("X.509").generateCertificates(input);
                if(certificates.size()!=1) throw new IllegalArgumentException("Expected one Collection certificate");
                pin=(X509Certificate)certificates.iterator().next();
            }
            pin.checkValidity();
            var store=KeyStore.getInstance(KeyStore.getDefaultType());store.load(null,null);store.setCertificateEntry("collection",pin);
            var factory=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());factory.init(store);
            var delegate=(X509ExtendedTrustManager)factory.getTrustManagers()[0];
            var tls=SSLContext.getInstance("TLS");tls.init(null,new javax.net.ssl.TrustManager[]{new PinnedTrust(delegate,pin)},null);
            client=HttpClient.newBuilder().sslContext(tls).connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NEVER).build();
        } catch(java.security.GeneralSecurityException | IOException error) {
            throw new IllegalArgumentException("Collection certificate configuration is invalid");
        }
    }
    public Receipt grant(Intent intent) {
        if(client==null) throw OnboardingException.unavailable();
        CompletableFuture<HttpResponse<byte[]>> pending=null;
        try {
            byte[] credential;
            try(var input=Files.newInputStream(settings.collectionTokenFile())) {credential=input.readNBytes(8193);}
            String token=new String(credential,StandardCharsets.UTF_8).trim();
            if(credential.length>8192 || token.isBlank() || token.contains("\n") || token.contains("\r")) throw OnboardingException.unavailable();
            String body=OnboardingJson.mapper().writeValueAsString(Map.of("grantId",intent.grantId(),
                    "rulesVersion",intent.rulesVersion(),"starterPolicyDigest",intent.starterPolicyDigest()));
            var request=HttpRequest.newBuilder(settings.collectionOrigin().resolve("/internal/v1/players/"+intent.playerId()+"/starter-grant"))
                    .timeout(Duration.ofSeconds(10)).header("Authorization","Bearer "+token)
                    .header("Accept","application/json").header("Content-Type","application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(body)).build();
            pending=client.sendAsync(request, info -> new LimitedBody());
            var response=pending.get(10,TimeUnit.SECONDS);
            if(response.statusCode()!=200 && response.statusCode()!=201) throw OnboardingException.unavailable();
            Receipt receipt=OnboardingJson.mapper().readValue(response.body(),Receipt.class);
            Onboarding.verify(intent,receipt);
            return receipt;
        } catch(InterruptedException error) {
            Thread.currentThread().interrupt();throw OnboardingException.unavailable();
        } catch(IOException | IllegalArgumentException | tools.jackson.core.JacksonException
                | java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException error) {
            throw OnboardingException.unavailable();
        } finally { if(pending!=null && !pending.isDone())pending.cancel(true); }
    }
    private static final class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> result=new CompletableFuture<>();
        private final ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        private Flow.Subscription subscription;
        @Override public CompletionStage<byte[]> getBody(){return result;}
        @Override public void onSubscribe(Flow.Subscription value){subscription=value;value.request(1);}
        @Override public void onNext(List<ByteBuffer> chunks){
            for(ByteBuffer chunk:chunks){
                if(bytes.size()+chunk.remaining()>65536){subscription.cancel();result.completeExceptionally(new IOException("Receipt size exceeded"));return;}
                byte[] part=new byte[chunk.remaining()];chunk.get(part);bytes.writeBytes(part);
            }
            subscription.request(1);
        }
        @Override public void onError(Throwable error){result.completeExceptionally(error);}
        @Override public void onComplete(){result.complete(bytes.toByteArray());}
    }
    private static final class PinnedTrust extends X509ExtendedTrustManager {
        private final X509ExtendedTrustManager delegate;
        private final X509Certificate pin;
        PinnedTrust(X509ExtendedTrustManager delegate,X509Certificate pin){this.delegate=delegate;this.pin=pin;}
        private void check(X509Certificate[] chain) throws java.security.cert.CertificateException {
            if(chain==null || chain.length==0 || !Arrays.equals(chain[0].getEncoded(),pin.getEncoded()))
                throw new java.security.cert.CertificateException("Collection pin mismatch");
            chain[0].checkValidity();
        }
        @Override public void checkServerTrusted(X509Certificate[] c,String a) throws java.security.cert.CertificateException {check(c);delegate.checkServerTrusted(c,a);}
        @Override public void checkServerTrusted(X509Certificate[] c,String a,java.net.Socket s) throws java.security.cert.CertificateException {check(c);delegate.checkServerTrusted(c,a,s);}
        @Override public void checkServerTrusted(X509Certificate[] c,String a,javax.net.ssl.SSLEngine e) throws java.security.cert.CertificateException {check(c);delegate.checkServerTrusted(c,a,e);}
        @Override public void checkClientTrusted(X509Certificate[] c,String a) throws java.security.cert.CertificateException {delegate.checkClientTrusted(c,a);}
        @Override public void checkClientTrusted(X509Certificate[] c,String a,java.net.Socket s) throws java.security.cert.CertificateException {delegate.checkClientTrusted(c,a,s);}
        @Override public void checkClientTrusted(X509Certificate[] c,String a,javax.net.ssl.SSLEngine e) throws java.security.cert.CertificateException {delegate.checkClientTrusted(c,a,e);}
        @Override public X509Certificate[] getAcceptedIssuers(){return delegate.getAcceptedIssuers();}
    }
}
