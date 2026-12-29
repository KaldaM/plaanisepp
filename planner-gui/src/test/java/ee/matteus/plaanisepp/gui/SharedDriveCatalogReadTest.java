package ee.matteus.plaanisepp.gui;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SharedDriveCatalogReadTest {
    @Test
    void onlyDriveFailuresOfferRetryAndTheSameRevisionCanRecover() throws Exception {
        var source = new CloudPlanRevision("client", "account-b", "folder", "folder", "file-a", "plan",
                "file-a", "", "a".repeat(64), Instant.now());
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var statuses = new java.util.concurrent.ConcurrentLinkedQueue<>(List.of(404, 502, 503, 200));
        server.createContext("/v1/plans/plan/revisions/file-a/content", exchange -> {
            try (exchange) {
                int status = statuses.remove();
                if (status == 200) {
                    exchange.getResponseHeaders().set("X-Plan-Folder", "folder");
                    exchange.getResponseHeaders().set("X-Plan-SHA256", source.sourceSha256());
                    exchange.sendResponseHeaders(200, 3);
                    exchange.getResponseBody().write(new byte[]{1, 2, 3});
                } else {
                    exchange.sendResponseHeaders(status, -1);
                }
            }
        });
        server.start();
        try {
            var catalog = new SharedDriveCatalog("http://127.0.0.1:" + server.getAddress().getPort());
            var denied = assertThrows(IOException.class, () -> catalog.readRevision("user", source, false));
            assertFalse(denied instanceof SharedDriveCatalog.DriveReadFailure);
            var missing = assertThrows(SharedDriveCatalog.DriveReadFailure.class,
                    () -> catalog.readRevision("user", source, false));
            assertTrue(missing.getMessage().contains("teenusekontol"));
            var expired = assertThrows(SharedDriveCatalog.DriveReadFailure.class,
                    () -> catalog.readRevision("user", source, false));
            assertTrue(expired.getMessage().contains("lugemisluba"));
            assertArrayEquals(new byte[]{1, 2, 3}, catalog.readRevision("user", source, false));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void serviceReadChecksBaseWithoutDownloadingAndRejectsChangedContent(@TempDir Path directory) throws Exception {
        var source = new CloudPlanRevision("client", "account-b", "folder", "folder", "file-a", "plan",
                "file-a", "", "a".repeat(64), Instant.now());
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var methods = new ArrayList<String>();
        server.createContext("/v1/plans/plan/revisions/file-a/content", exchange -> {
            try (exchange) {
                if (!"Bearer desktop-user".equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                    exchange.sendResponseHeaders(401, -1);
                    return;
                }
                methods.add(exchange.getRequestMethod());
                exchange.getResponseHeaders().set("X-Plan-Folder", "folder");
                exchange.getResponseHeaders().set("X-Plan-SHA256", source.sourceSha256());
                if (exchange.getRequestMethod().equals("HEAD")) {
                    exchange.sendResponseHeaders(200, -1);
                } else {
                    exchange.sendResponseHeaders(200, 3);
                    exchange.getResponseBody().write(new byte[]{1, 2, 3});
                }
            }
        });
        server.start();
        try {
            var catalog = new SharedDriveCatalog("http://127.0.0.1:" + server.getAddress().getPort());
            assertThrows(IOException.class, () -> catalog.readRevision("other", source, false));
            catalog.readRevision("desktop-user", source, true);
            var bytes = catalog.readRevision("desktop-user", source, false);
            assertEquals(List.of("HEAD", "GET"), methods);
            var copies = new LocalPlanWorkingCopyRepository(directory);
            assertThrows(IOException.class, () -> copies.importWorkingCopy(ignored -> new ByteArrayInputStream(bytes), source));
            assertTrue(copies.workingCopies().isEmpty());
        } finally {
            server.stop(0);
        }
    }
}
