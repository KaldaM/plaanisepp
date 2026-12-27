package ee.matteus.plaanisepp.gui;

import ee.matteus.plaanisepp.core.model.EventPlan;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PlanFileSessionTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void saveAndLoadTrackCurrentFileAndDirectory() throws IOException {
        PlanFileSession session = new PlanFileSession();
        EventPlan plan = new EventPlan("Testplaan");
        File file = temporaryDirectory.resolve("test.pplan").toFile();

        session.save(plan, file);

        assertEquals(file, session.currentFile());
        assertEquals(temporaryDirectory.toFile(), session.initialDirectory());
        assertEquals("Testplaan", session.load(file).name());
        assertEquals(file, session.currentFile());
    }

    @Test
    void staleWindowCanSaveItsOwnCopyOrReloadWithoutOverwritingTheWinner() throws IOException {
        var first = new PlanFileSession();
        var second = new PlanFileSession();
        File original = temporaryDirectory.resolve("shared.pplan").toFile();
        first.save(new EventPlan("Algus"), original);
        var otherPlan = second.load(original);
        String oldHash = second.currentHash();
        first.save(new EventPlan("Katse H"), original);
        otherPlan.rename("Katse I");

        assertThrows(PlanFileSession.FileConflict.class, () -> second.save(otherPlan, original));
        assertThrows(PlanFileSession.FileConflict.class, () -> second.save(otherPlan,
                temporaryDirectory.resolve(".").resolve("shared.pplan").toFile()));
        assertEquals(oldHash, second.currentHash());
        assertEquals(original, second.currentFile());
        assertEquals("Katse I", otherPlan.name());
        assertThrows(IOException.class, () -> second.saveCopy(otherPlan, original));
        File copy = temporaryDirectory.resolve("copy.pplan").toFile();
        second.saveCopy(otherPlan, copy);
        assertEquals(copy, second.currentFile());
        assertEquals("Katse I", second.load(copy).name());
        assertEquals("Katse H", second.load(original).name());
        second.save(new EventPlan("Uus seis"), original);
        assertEquals("Uus seis", first.load(original).name());
    }

    @Test
    void deletingTheOpenFileRequiresASeparateSave() throws IOException {
        var session = new PlanFileSession();
        File original = temporaryDirectory.resolve("missing.pplan").toFile();
        var plan = new EventPlan("Testplaan");
        session.save(plan, original);
        Files.delete(original.toPath());
        assertThrows(PlanFileSession.FileConflict.class, () -> session.save(plan, original));
        assertFalse(original.exists());
        session.saveCopy(plan, temporaryDirectory.resolve("copy.pplan").toFile());
    }

    @Test
    void concurrentSavesFromTheSameBaseHaveExactlyOneWinner() throws Exception {
        var a = new PlanFileSession();
        var b = new PlanFileSession();
        File file = temporaryDirectory.resolve("shared.pplan").toFile();
        a.save(new EventPlan("Algus"), file);
        b.load(file);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var left = pool.submit(() -> trySave(a, file, "H", start));
            var right = pool.submit(() -> trySave(b, file, "I", start));
            start.countDown();
            String winner = left.get() + right.get();
            assertEquals(1, winner.length());
            assertEquals(winner, new PlanFileSession().load(file).name());
        }
    }

    private static String trySave(PlanFileSession session, File file, String name,
                                  CountDownLatch start) throws Exception {
        start.await();
        try {
            session.save(new EventPlan(name), file);
            return name;
        } catch (PlanFileSession.FileConflict conflict) {
            return "";
        }
    }

    @Test
    void clearingCurrentFileKeepsLastUsedDirectory() throws IOException {
        PlanFileSession session = new PlanFileSession();
        File file = temporaryDirectory.resolve("test.pplan").toFile();
        session.save(new EventPlan("Testplaan"), file);

        session.clearCurrentFile();

        assertNull(session.currentFile());
        assertEquals(temporaryDirectory.toFile(), session.initialDirectory());
    }

    @Test
    void failedLoadDoesNotReplaceCurrentFile() throws IOException {
        PlanFileSession session = new PlanFileSession();
        File savedFile = temporaryDirectory.resolve("saved.pplan").toFile();
        session.save(new EventPlan("Testplaan"), savedFile);
        File invalidFile = temporaryDirectory.resolve("invalid.pplan").toFile();
        Files.writeString(invalidFile.toPath(), "formatVersion=999");

        assertThrows(IOException.class, () -> session.load(invalidFile));

        assertEquals(savedFile, session.currentFile());
    }
}
