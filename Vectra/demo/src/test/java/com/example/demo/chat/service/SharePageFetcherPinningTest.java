package com.example.demo.chat.service;

import com.sun.net.httpserver.HttpServer;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SharePageFetcherPinningTest {
    @Test
    void actualConnectionUsesValidatedAddress() throws Exception {
        AtomicReference<InetSocketAddress> remote = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            remote.set(exchange.getRemoteAddress());
            byte[] body = "ok".getBytes();
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            SharePageFetcher fetcher = new SharePageFetcher();
            var pinned = InetAddress.getByName("127.0.0.1");
            try (CloseableHttpClient client = fetcher.clientFor(new SharePageFetcher.Resolution("pinned.test", new InetAddress[]{pinned}))) {
                var response = client.execute(new HttpGet("http://pinned.test:" + server.getAddress().getPort() + "/"));
                assertEquals(200, response.getCode());
                EntityUtils.consume(response.getEntity());
                response.close();
            }
            assertEquals("127.0.0.1", remote.get().getAddress().getHostAddress());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void resolverDoesNotPerformASecondDnsLookup() throws Exception {
        var first = InetAddress.getByName("127.0.0.1");
        var resolver = new SharePageFetcher.PinnedResolver("stable.test", new InetAddress[]{first});
        assertEquals(first, resolver.resolve("stable.test")[0]);
        assertThrows(java.net.UnknownHostException.class, () -> resolver.resolve("other.test"));
        // Mutating the source array after construction cannot change the pinned result.
        var source = new InetAddress[]{first};
        var pinned = new SharePageFetcher.PinnedResolver("stable.test", source);
        source[0] = InetAddress.getByName("127.0.0.2");
        assertEquals(first, pinned.resolve("stable.test")[0]);
    }
}
