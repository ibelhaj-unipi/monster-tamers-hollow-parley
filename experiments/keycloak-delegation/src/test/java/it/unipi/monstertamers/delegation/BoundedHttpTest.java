package it.unipi.monstertamers.delegation;

import static org.junit.jupiter.api.Assertions.*;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

class BoundedHttpTest {
    @Test void boundedBodyCompletesAndOversizedBodyIsCancelled() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            byte[] data = "source-state".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,data.length);
            try (var out=exchange.getResponseBody()) { out.write(data); }
        });
        server.start();
        try (var client=HttpClient.newHttpClient()) {
            var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/")).build();
            assertEquals("source-state",new String(BoundedHttp.send(client,request,Duration.ofSeconds(2),32).body(),java.nio.charset.StandardCharsets.UTF_8));
            var failure=assertThrows(ExecutionException.class, () -> BoundedHttp.send(client,request,Duration.ofSeconds(2),4));
            assertInstanceOf(java.io.IOException.class,failure.getCause());
        } finally { server.stop(0); }
    }
    @Test void overallDeadlineIncludesAStalledResponseBody() throws Exception {
        var release=new CountDownLatch(1);
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange->{
            exchange.sendResponseHeaders(200,0);exchange.getResponseBody().write('x');exchange.getResponseBody().flush();
            try { release.await(3,TimeUnit.SECONDS); }
            catch (InterruptedException error) { Thread.currentThread().interrupt(); }
            finally { exchange.close(); }
        });
        server.start();
        try (var client=HttpClient.newHttpClient()) {
            var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/")).build();
            assertThrows(TimeoutException.class,()->BoundedHttp.send(client,request,Duration.ofMillis(200),32));
        } finally { release.countDown();server.stop(0); }
    }
}
