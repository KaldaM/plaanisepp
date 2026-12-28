package ee.matteus.plaanisepp.gui;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PublishedViewsTest {
    @Test
    void editorOpensAndRevokesOnlyTheSelectedActiveLink() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var calls = new ArrayList<String>();
        String id = "13d85318-98ae-4a56-b6dc-e67c4f144996";
        server.createContext("/v1/publications", exchange -> {
            try (exchange) {
                String path = exchange.getRequestURI().getPath();
                calls.add(exchange.getRequestMethod() + " " + path);
                String token = exchange.getRequestHeaders().getFirst("Authorization");
                if (!"Bearer editor".equals(token)) {
                    exchange.sendResponseHeaders(404, -1);
                    return;
                }
                String response = path.equals("/v1/publications") ? """
                        {"publications":[
                          {"id":"%s","festivalName":"Sügis","planName":"Lava","publishedBy":"Kadi",
                           "publishedAt":"2026-09-10T12:00:00Z","revokedAt":null},
                          {"id":"00000000-0000-0000-0000-000000000001","festivalName":"Sügis",
                           "planName":"Lava","publishedBy":"","publishedAt":"2026-09-09T12:00:00Z",
                           "revokedAt":"2026-09-10T12:02:00Z"}]}
                        """.formatted(id) : "{\"id\":\"" + id + "\"}";
                var bytes = response.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try {
            String origin = "http://127.0.0.1:" + server.getAddress().getPort();
            var catalog = new SharedDriveCatalog(origin);
            var views = catalog.publications("editor");
            assertEquals(2, views.size());
            var active = views.getFirst();
            assertTrue(active.active());
            assertEquals("Kadi", active.publishedBy());
            assertEquals("Sügis", active.festivalName());
            assertEquals("Lava", active.planName());
            assertEquals(URI.create(origin + "/share/" + id), catalog.shareLink(active));
            assertFalse(views.getLast().active());
            assertThrows(IOException.class, () -> catalog.revokePublication("editor", views.getLast()));
            catalog.revokePublication("editor", active);
            assertEquals(List.of("GET /v1/publications", "POST /v1/publications/" + id + "/revoke"), calls);
            assertThrows(IOException.class, () -> catalog.revokePublication("reader", active));
        } finally {
            server.stop(0);
        }
    }
}
