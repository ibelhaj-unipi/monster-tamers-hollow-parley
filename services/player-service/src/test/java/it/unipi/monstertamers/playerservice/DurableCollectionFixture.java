package it.unipi.monstertamers.playerservice;

import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.net.ssl.SSLContext;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import it.unipi.monstertamers.playerservice.onboarding.*;
import static it.unipi.monstertamers.playerservice.onboarding.Onboarding.*;

/** Test provider only: the Collection implementation does not yet offer this contract. */
final class DurableCollectionFixture implements AutoCloseable {
    final JdbcTemplate runtime;
    final RSAKey signing;
    final String issuer, sourceToken;
    final OnboardingTlsFixture tls;
    final SSLContext sourceTrust;
    final AtomicReference<String> playerOrigin = new AtomicReference<>();
    final AtomicBoolean dropAcknowledgement = new AtomicBoolean(), corruptReceipt = new AtomicBoolean();
    final AtomicReference<Throwable> failure = new AtomicReference<>();
    final AtomicInteger sourceReads = new AtomicInteger();
    private final ExecutorService executor = Executors.newFixedThreadPool(8);
    private HttpsServer server;
    private int port;

    DurableCollectionFixture(JdbcTemplate runtime, RSAKey signing, String issuer, String sourceToken,
            OnboardingTlsFixture tls, SSLContext sourceTrust) {
        this.runtime=runtime; this.signing=signing; this.issuer=issuer; this.sourceToken=sourceToken;
        this.tls=tls; this.sourceTrust=sourceTrust;
    }
    void start() throws Exception {
        server=HttpsServer.create(new InetSocketAddress("127.0.0.1",port),0);
        port=server.getAddress().getPort();
        server.setHttpsConfigurator(new HttpsConfigurator(tls.context()));
        server.setExecutor(executor); server.createContext("/",this::handle); server.start();
    }
    void stop() { if(server!=null){server.stop(0);server=null;} }
    String origin() { return "https://127.0.0.1:"+port; }
    private void handle(HttpExchange exchange) {
        try {
            if(!authorized(exchange)){reply(exchange,401,"{}");return;}
            if(!exchange.getRequestMethod().equals("PUT") || !exchange.getRequestURI().getPath()
                    .matches("/internal/v1/players/[0-9a-f-]{36}/starter-grant")){reply(exchange,404,"{}");return;}
            UUID player=UUID.fromString(exchange.getRequestURI().getPath().split("/")[4]);
            byte[] bytes=exchange.getRequestBody().readNBytes(4097);
            if(bytes.length>4096){reply(exchange,413,"{}");return;}
            JsonNode command=OnboardingJson.mapper().readTree(bytes);
            if(command.size()!=3 || !command.has("grantId") || !command.has("rulesVersion") || !command.has("starterPolicyDigest")){
                reply(exchange,400,"{}");return;
            }
            String existing=read(player);
            if(existing!=null){if(dropAcknowledgement.get()){exchange.close();return;}replay(exchange,command,existing);return;}
            var request=HttpRequest.newBuilder(URI.create(playerOrigin.get()+"/internal/v1/players/"+player+"/onboarding"))
                    .timeout(java.time.Duration.ofSeconds(5)).header("Authorization","Bearer "+sourceToken).GET().build();
            sourceReads.incrementAndGet();
            var source=HttpClient.newBuilder().sslContext(sourceTrust).followRedirects(HttpClient.Redirect.NEVER).build()
                    .send(request,HttpResponse.BodyHandlers.ofString());
            if(source.statusCode()!=200){reply(exchange,409,"{}");return;}
            var verified=OnboardingJson.mapper().readTree(source.body());
            for(String field:List.of("grantId","rulesVersion","starterPolicyDigest"))
                if(!verified.path(field).equals(command.path(field))){reply(exchange,409,"{}");return;}
            if(!verified.path("playerId").asText().equals(player.toString()) || !verified.path("charterSelected").asBoolean()
                    || !verified.path("requested").asBoolean() || !RULES.equals(command.path("rulesVersion").asText())
                    || !POLICY.equals(command.path("starterPolicyDigest").asText())){reply(exchange,409,"{}");return;}
            var intent=new Intent(player,UUID.fromString(command.path("grantId").asText()),RULES,POLICY);
            String body;
            boolean created=false;
            try(var connection=Objects.requireNonNull(runtime.getDataSource()).getConnection()) {
                connection.setAutoCommit(false);
                try(var lock=connection.prepareStatement("SELECT pg_advisory_xact_lock(hashtextextended(?,0))")){
                    lock.setString(1,player.toString());lock.execute();
                }
                try(var query=connection.prepareStatement("SELECT receipt FROM collection_fixture.grants WHERE player_id=?")){
                    query.setObject(1,player);
                    try(var result=query.executeQuery()){body=result.next()?result.getString(1):null;}
                }
                if(body==null){
                    var receipt=new Receipt(UUID.randomUUID(),player,intent.grantId(),RULES,POLICY,
                            List.of(new Starter("Mossgrum",1),new Starter("Quillwick",1),new Starter("Glimmoth",1)),"controlled-fixture-v1",Instant.now());
                    body=OnboardingJson.mapper().writeValueAsString(receipt);
                    try(var insert=connection.prepareStatement("INSERT INTO collection_fixture.grants VALUES (?,?)")){
                        insert.setObject(1,player);insert.setString(2,body);insert.executeUpdate();
                    }
                    for(var starter:receipt.starters())try(var insert=connection.prepareStatement("INSERT INTO collection_fixture.monsters VALUES (?,?,?)")){
                        insert.setObject(1,player);insert.setString(2,starter.species());insert.setInt(3,starter.initialBond());insert.executeUpdate();
                    }
                    created=true;
                }
                connection.commit();
            }
            if(!matches(command,body)){reply(exchange,409,"{}");return;}
            if(dropAcknowledgement.get()){exchange.close();return;}
            if(corruptReceipt.get())body=body.replace("Mossgrum","ArbitraryMonster");
            reply(exchange,created?201:200,body);
        } catch(Throwable error){failure.compareAndSet(null,error);try{reply(exchange,500,"{}");}catch(Exception ignored){exchange.close();}}
        finally {exchange.close();}
    }
    private boolean authorized(HttpExchange e) {
        try {
            String authorization=e.getRequestHeaders().getFirst("Authorization");
            if(authorization==null || !authorization.startsWith("Bearer "))return false;
            var jwt=SignedJWT.parse(authorization.substring(7));var claims=jwt.getJWTClaimsSet();var now=Instant.now();
            return jwt.getHeader().getAlgorithm().equals(com.nimbusds.jose.JWSAlgorithm.RS256)
                    && jwt.verify(new RSASSAVerifier(signing.toRSAPublicKey())) && issuer.equals(claims.getIssuer())
                    && "player-account".equals(claims.getSubject()) && "player-service".equals(claims.getStringClaim("azp"))
                    && claims.getAudience().containsAll(List.of("collection-service","collection-service-internal"))
                    && "collection:starter-grant:write".equals(claims.getStringClaim("scope"))
                    && claims.getExpirationTime()!=null && claims.getExpirationTime().toInstant().isAfter(now)
                    && claims.getIssueTime()!=null && !claims.getIssueTime().toInstant().isAfter(now.plusSeconds(30))
                    && (claims.getNotBeforeTime()==null || !claims.getNotBeforeTime().toInstant().isAfter(now.plusSeconds(30)));
        }catch(Exception invalid){return false;}
    }
    String read(UUID player) {
        var receipts=runtime.queryForList("SELECT receipt FROM collection_fixture.grants WHERE player_id=?",String.class,player);
        return receipts.isEmpty()?null:receipts.getFirst();
    }
    private boolean matches(JsonNode command,String body) {
        var receipt=OnboardingJson.mapper().readTree(body);
        return List.of("grantId","rulesVersion","starterPolicyDigest").stream().allMatch(field->command.path(field).equals(receipt.path(field)));
    }
    private void replay(HttpExchange e,JsonNode command,String body) throws Exception {
        reply(e,matches(command,body)?200:409,matches(command,body)?body:"{}");
    }
    private static void reply(HttpExchange e,int status,String body) throws Exception {
        byte[] bytes=body.getBytes(StandardCharsets.UTF_8);e.getResponseHeaders().set("Content-Type","application/json");
        e.sendResponseHeaders(status,bytes.length);try(var stream=e.getResponseBody()){stream.write(bytes);}
    }
    @Override public void close(){stop();executor.shutdownNow();}
}
