package ee.matteus.plaanisepp.gui;

import ee.matteus.plaanisepp.core.model.EventPlan;
import ee.matteus.plaanisepp.core.service.PlanFileService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalPlanWorkingCopyRepositoryTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void importedWorkingCopyAndRev1BindingSurviveRepositoryRestartAndOfflineOpen() throws Exception {
        Path remotePlan = temporaryDirectory.resolve("remote.pplan");
        new PlanFileService().save(new EventPlan("Pilvest toodud"), remotePlan);
        byte[] remoteBytes = Files.readAllBytes(remotePlan);
        CloudPlanRevision revision = revision(sha256(remoteBytes));

        LocalPlanWorkingCopyRepository first = new LocalPlanWorkingCopyRepository(
                temporaryDirectory.resolve("working-copies")
        );
        LocalPlanWorkingCopyRepository.WorkingCopy imported = first.importWorkingCopy(
                ignored -> new ByteArrayInputStream(remoteBytes), revision
        );
        Files.delete(remotePlan); // The later open proves no provider or source file is involved.

        LocalPlanWorkingCopyRepository restarted = new LocalPlanWorkingCopyRepository(
                temporaryDirectory.resolve("working-copies")
        );
        LocalPlanWorkingCopyRepository.WorkingCopy restored = restarted.workingCopies().getFirst();

        assertEquals(imported.id(), restored.id());
        assertEquals(revision, restored.cloudRevision());
        assertEquals("Pilvest toodud", restarted.open(restored).name());
        restarted.save(restored, new EventPlan("Muudetud internetita"));
        LocalPlanWorkingCopyRepository afterEdit = new LocalPlanWorkingCopyRepository(
                temporaryDirectory.resolve("working-copies"));
        assertEquals("Muudetud internetita", afterEdit.open(afterEdit.workingCopies().getFirst()).name());
        assertEquals(revision, afterEdit.workingCopies().getFirst().cloudRevision());
        assertTrue(Files.isRegularFile(restored.localFile()));
        assertFalse(Files.readString(temporaryDirectory.resolve("working-copies/working-copies.properties"))
                .contains("token"));
    }

    @Test
    void localPlanIsSavedAndOpenedWithoutCloudAccount() throws Exception {
        LocalPlanWorkingCopyRepository repository = new LocalPlanWorkingCopyRepository(
                temporaryDirectory.resolve("working-copies")
        );

        LocalPlanWorkingCopyRepository.WorkingCopy local = repository.createLocalPlan(new EventPlan("Ainult kohalik"));

        assertNull(local.cloudRevision());
        assertEquals("Ainult kohalik", repository.open(local).name());
        assertNotNull(local.localFile());
    }

    @Test
    void importedOldExternalMapIsKeptButMarkedForBaseMapSelection() throws Exception {
        byte[] oldPlan = (
                "formatVersion=1\n"
                        + "plan.name=Vana kaart\n"
                        + "plan.mapImagePath=/kadunud/kaart.png\n"
        ).getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        CloudPlanRevision revision = revision(sha256(oldPlan));
        LocalPlanWorkingCopyRepository repository = new LocalPlanWorkingCopyRepository(
                temporaryDirectory.resolve("working-copies")
        );

        LocalPlanWorkingCopyRepository.WorkingCopy imported = repository.importWorkingCopy(
                ignored -> new ByteArrayInputStream(oldPlan), revision
        );

        assertTrue(imported.requiresBaseMap());
        EventPlan recoveredPlan = repository.openWithoutBaseMap(imported);
        assertEquals("Vana kaart", recoveredPlan.name());
        assertThrows(LocalPlanWorkingCopyRepository.MissingBaseMapException.class, () -> repository.open(imported));

        recoveredPlan.setMapImagePath("classpath:/maps/tavakaart.png");
        LocalPlanWorkingCopyRepository.WorkingCopy withBaseMap = repository.save(imported, recoveredPlan);

        assertFalse(withBaseMap.requiresBaseMap());
        assertEquals("Vana kaart", repository.open(withBaseMap).name());
    }

    @Test
    void failedRegistryWriteDoesNotRegisterCopyInMemoryAndPreservesPlan() throws Exception {
        Path directory = temporaryDirectory.resolve("working-copies");
        LocalPlanWorkingCopyRepository repository = new LocalPlanWorkingCopyRepository(directory);
        Path registry = directory.resolve("working-copies.properties");
        Files.createDirectory(registry);
        Files.writeString(registry.resolve("blocker"), "prevent replacement");

        assertThrows(java.io.IOException.class, () -> repository.createLocalPlan(new EventPlan("Säilinud")));
        assertTrue(repository.workingCopies().isEmpty());
        try (var files = Files.list(directory.resolve("plans"))) {
            Path saved = files.findFirst().orElseThrow();
            assertEquals("Säilinud", new PlanFileService().load(saved).name());
        }
        Files.delete(registry.resolve("blocker"));
        Files.delete(registry);
        repository.createLocalPlan(new EventPlan("Järgmine"));
        assertEquals(1, new LocalPlanWorkingCopyRepository(directory).workingCopies().size());
    }

    @Test
    void invalidDownloadLeavesNoRegisteredOrTemporaryCopy() throws Exception {
        Path directory = temporaryDirectory.resolve("working-copies");
        LocalPlanWorkingCopyRepository repository = new LocalPlanWorkingCopyRepository(directory);
        assertThrows(java.io.IOException.class, () -> repository.importWorkingCopy(
                ignored -> new ByteArrayInputStream(new byte[] {1, 2, 3}), revision("0".repeat(64))));
        assertTrue(repository.workingCopies().isEmpty());
        try (var files = Files.list(directory.resolve("plans"))) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void catalogueUsesConfirmedPlanNameAndRejectsUnsentChanges() throws Exception {
        Path source = temporaryDirectory.resolve("confirmed.pplan");
        var plans = new PlanFileService();
        plans.save(new EventPlan("Pilvekatse3"), source);
        byte[] bytes = Files.readAllBytes(source);
        var repository = new LocalPlanWorkingCopyRepository(temporaryDirectory.resolve("catalog-copies"));
        var copy = repository.importWorkingCopy(ignored -> new ByteArrayInputStream(bytes), revision(sha256(bytes)));

        assertEquals("Pilvekatse3", repository.confirmedPlanName(copy));
        repository.save(copy, new EventPlan("Pilvekatse4"));
        assertThrows(java.io.IOException.class, () -> repository.confirmedPlanName(copy));
    }

    @Test
    void savedAsInWorkingCopyDirectoryIsNotAlreadyRegistered() throws Exception {
        Path directory = temporaryDirectory.resolve("working-copies");
        var repository = new LocalPlanWorkingCopyRepository(directory);
        Path savedAs = directory.resolve("plans/laheplaan.pplan");
        var files = new PlanFileService();
        files.save(new EventPlan("Lahe plaan"), savedAs);

        assertTrue(repository.findWorkingCopy(savedAs).isEmpty());
        var copy = repository.createLocalPlan(files.load(savedAs));
        var reopened = new LocalPlanWorkingCopyRepository(directory);
        assertEquals(copy, reopened.findWorkingCopy(copy.localFile()).orElseThrow());
        assertTrue(reopened.findWorkingCopy(savedAs).isEmpty());
        assertEquals("Lahe plaan", files.readMetadata(savedAs).planName());
    }

    @Test
    void confirmedUploadsQueueCatalogueUpdatesInOrderAcrossRestarts() throws Exception {
        Path directory = temporaryDirectory.resolve("catalog-outbox");
        var repository = new LocalPlanWorkingCopyRepository(directory);
        var copy = repository.createLocalPlan(new EventPlan("Plaan"));
        Path file = copy.localFile();
        String address = "http://127.0.0.1:8787";
        var base = new CloudPlanRevision("client", "account", "root", "folder", "base", "plan",
                "rev-0", "", "0".repeat(64), Instant.EPOCH);
        var next = new CloudPlanRevision("client", "account", "root", "folder", "next", "plan",
                "rev-1", "base", "1".repeat(64), Instant.EPOCH);
        var newer = new CloudPlanRevision("client", "account", "root", "folder", "newer", "plan",
                "rev-2", "next", "2".repeat(64), Instant.EPOCH);

        repository.confirmUpload(copy, base, address, DriveRevisionDetails.UNKNOWN);
        copy = repository.findWorkingCopy(file).orElseThrow();
        assertTrue(copy.catalogOutbox().isEmpty());
        var details = new DriveRevisionDetails("2026-11-30T12:00:00Z", "Testija");
        repository.confirmUpload(copy, next, address, details);
        repository.confirmUpload(repository.findWorkingCopy(file).orElseThrow(), newer, address, DriveRevisionDetails.UNKNOWN);

        var reopened = new LocalPlanWorkingCopyRepository(directory);
        var restored = reopened.findWorkingCopy(file).orElseThrow();
        assertEquals(newer, restored.cloudRevision());
        assertEquals(java.util.List.of("next", "newer"), restored.catalogOutbox().stream()
                .map(LocalPlanWorkingCopyRepository.CatalogUpdate::fileId).toList());
        var first = restored.catalogOutbox().getFirst();
        assertEquals("base", first.baseFileId());
        assertEquals(address, first.address());
        assertEquals(details, first.details());
        reopened.acknowledgeCatalogUpdate(restored, first);

        var afterRetry = new LocalPlanWorkingCopyRepository(directory).findWorkingCopy(file).orElseThrow();
        assertEquals(newer, afterRetry.cloudRevision());
        assertEquals("newer", afterRetry.catalogOutbox().getFirst().fileId());
    }

    private static CloudPlanRevision revision(String hash) {
        return new CloudPlanRevision(
                "connection-1", "google-subject", "root-1", "festival-1", "file-1",
                "plan-1", "revision-1", "base-1", hash, Instant.parse("2026-09-08T10:15:30Z")
        );
    }

    private static String sha256(byte[] data) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    }
}
