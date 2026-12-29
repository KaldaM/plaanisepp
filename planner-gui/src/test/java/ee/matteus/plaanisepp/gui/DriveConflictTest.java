package ee.matteus.plaanisepp.gui;

import com.sun.net.httpserver.HttpServer;
import ee.matteus.plaanisepp.core.model.EventPlan;
import ee.matteus.plaanisepp.core.model.Position;
import ee.matteus.plaanisepp.core.model.Tent;
import ee.matteus.plaanisepp.core.service.PlanFileService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DriveConflictTest {
    private static SharedDriveCatalog.PlanRef ref(String id) {
        return new SharedDriveCatalog.PlanRef("plan", "Katse <A>", "folder", id, "a".repeat(64),
                true, true, DriveRevisionDetails.UNKNOWN);
    }

    @Test
    void conflictIsClearedAfterResolutionAndTheOpenBranchComesFirst() {
        var a = ref("left");
        var b = ref("right");
        var c = ref("third");
        assertTrue(DriveConflictMonitor.orderedBranches(List.of(), "left").isEmpty());
        assertTrue(DriveConflictMonitor.orderedBranches(List.of(a), "right").isEmpty());
        assertEquals(List.of(b, a), DriveConflictMonitor.orderedBranches(List.of(a, b), "right"));
        assertEquals(List.of(b, a, c), DriveConflictMonitor.orderedBranches(List.of(a, b, c), "right"));
        assertEquals(List.of(a, b), DriveConflictMonitor.orderedBranches(List.of(a, b), "base"));
    }

    @Test
    void otherWindowTargetsOnlyAlternativeHeadsEvenIfLocalVersionIsAnOlderBase() {
        var left = ref("left");
        var right = ref("right");
        var third = ref("third");
        assertEquals(List.of(right), DriveConflictMonitor.otherBranches(List.of(left, right), "left"));
        assertEquals(List.of(left), DriveConflictMonitor.otherBranches(List.of(left, right), "right"));
        assertEquals(List.of(left, third), DriveConflictMonitor.otherBranches(List.of(left, right, third), "right"));
        assertEquals(List.of(left, right), DriveConflictMonitor.otherBranches(List.of(left, right), "old"));
    }

    @Test
    void checkIsScopedToTheWorkingCopyAndIgnoresUnrelatedBranches() throws Exception {
        var source = new CloudPlanRevision("client", "user", "folder", "folder", "left", "plan",
                "left", "", "a".repeat(64), Instant.EPOCH);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/festivals", exchange -> {
            try (exchange) {
                if (!"planId=plan".equals(exchange.getRequestURI().getQuery())
                        || !List.of("Bearer session", "Bearer viewer").contains(exchange.getRequestHeaders().getFirst("Authorization"))) {
                    exchange.sendResponseHeaders(401, -1);
                    return;
                }
                var bytes = """
                    {"subject":"user","festivals":[
                    {"id":"f","name":"Festival","role":"editor","driveFolderId":"folder","serviceRead":true,
                     "plans":[{"id":"other","name":"Other","revisions":[{"driveFileId":"other","sha256":"HASH"}]},
                     {"id":"plan","name":"Test","status":"conflict","revisions":[
                     {"driveFileId":"left","sha256":"HASH"},{"driveFileId":"right","sha256":"HASH"}]}]},
                    {"id":"another","driveFolderId":"wrong","plans":[{"id":"plan","revisions":[
                     {"driveFileId":"elsewhere","sha256":"HASH"}]}]}]}
                    """.replace("HASH", "a".repeat(64))
                        .replace("editor", "Bearer viewer".equals(exchange.getRequestHeaders().getFirst("Authorization"))
                                ? "viewer" : "editor").getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try {
            var catalog = new SharedDriveCatalog("http://127.0.0.1:" + server.getAddress().getPort());
            var heads = catalog.activeBranches("session", source);
            assertEquals(List.of("left", "right"), heads.stream().map(SharedDriveCatalog.PlanRef::fileId).toList());
            assertTrue(heads.stream().allMatch(row -> row.serviceRead() && row.conflict()));
            catalog.requireActiveEditor("session", source);
            assertThrows(IOException.class, () -> catalog.requireActiveEditor("viewer", source));
            assertThrows(IOException.class, () -> catalog.requireActiveEditor("wrong", source));
            for (var rejected : List.of(
                    new CloudPlanRevision("client", "user", "folder", "folder", "retired", "plan",
                            "retired", "", "a".repeat(64), Instant.EPOCH),
                    new CloudPlanRevision("client", "user", "folder", "folder", "left", "plan",
                            "left", "", "b".repeat(64), Instant.EPOCH),
                    new CloudPlanRevision("client", "user", "folder", "wrong", "elsewhere", "plan",
                            "elsewhere", "", "a".repeat(64), Instant.EPOCH))) {
                assertThrows(IOException.class, () -> catalog.requireActiveEditor("session", rejected));
            }
            assertThrows(IOException.class, () -> catalog.activeBranches("wrong", source));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void senderGetsAConflictAcknowledgementWithoutLosingTheSuccessfulUpload() throws Exception {
        var festival = new SharedDriveCatalog.Festival("fest", "Festival", "folder", true, List.of(ref("left")));
        var listing = new SharedDriveCatalog.Listing("user", List.of(festival));
        var update = new LocalPlanWorkingCopyRepository.CatalogUpdate("", "plan", "folder", "right", "base",
                "b".repeat(64), DriveRevisionDetails.UNKNOWN);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/festivals/fest/plans/plan/revisions", exchange -> {
            try (exchange) {
                var response = """
                        {"driveFileId":"right","conflict":true}
                        """.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, response.length);
                exchange.getResponseBody().write(response);
            }
        });
        server.start();
        try {
            var catalog = new SharedDriveCatalog("http://127.0.0.1:" + server.getAddress().getPort());
            assertEquals(SharedDriveCatalog.AppendResult.CONFLICT,
                    catalog.appendIfRegistered("session", listing, update));
            assertEquals(SharedDriveCatalog.AppendResult.NOT_REGISTERED,
                    catalog.appendIfRegistered("session", new SharedDriveCatalog.Listing("user", List.of()), update));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void comparisonKeepsTwoIndependentCloudSnapshotsAndEscapesTheirLabels(@TempDir Path temp) throws Exception {
        var a = new EventPlan("Festival");
        var b = new EventPlan("Festival");
        a.addObject(new Tent("a", "Katse A <telk>", new Position(10, 10)));
        b.addObject(new Tent("b", "Katse B", new Position(120, 10)));
        Path file = temp.resolve("left.pplan");
        new PlanFileService().save(a, file);
        var saved = DriveBranchComparison.load(Files.readAllBytes(file));
        var pair = new DriveBranchComparison.Pair(ref("left"), ref("right"));
        Path page = DriveBranchComparison.write(pair, saved, b);
        String html = Files.readString(page);
        assertTrue(html.contains("Katse A &lt;telk&gt;"));
        assertTrue(html.contains("Katse B"));
        assertFalse(html.contains("<telk>"));
        assertTrue(html.contains("Katse &lt;A&gt;"));
        assertTrue(Files.readString(page.resolveSibling("A.html")).contains("Katse A"));
        assertTrue(Files.readString(page.resolveSibling("B.html")).contains("Katse B"));
        assertTrue(a.findObject("b").isEmpty());
        assertTrue(b.findObject("a").isEmpty());
        assertThrows(IOException.class, () -> DriveBranchComparison.load(new byte[0]));
    }
}
