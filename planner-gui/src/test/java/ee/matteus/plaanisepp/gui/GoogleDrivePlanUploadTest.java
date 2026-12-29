package ee.matteus.plaanisepp.gui;

import com.fasterxml.jackson.databind.ObjectMapper;
import ee.matteus.plaanisepp.core.model.EventPlan;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GoogleDrivePlanUploadTest {
    @Test
    void teamUploadRequiresEditorAndMatchingFolderAndRejectsDuplicateRegistration() throws Exception {
        var festival = new SharedDriveCatalog.Festival("fest", "Festival", "folder", true, java.util.List.of());
        var viewer = new SharedDriveCatalog.Festival("fest", "Festival", "folder", false, java.util.List.of());
        var team = new GoogleDrivePlanUpload.TeamDestination(festival, "user");
        assertTrue(SharedDriveCatalogDialog.canRegister(festival, null));
        assertFalse(SharedDriveCatalogDialog.canRegister(viewer, null));
        team.check("folder");
        assertThrows(IOException.class, () -> team.check("wrong"));
        assertThrows(IOException.class, () -> new GoogleDrivePlanUpload.TeamDestination(viewer, "user").check("folder"));
        var source = new CloudPlanRevision("client", "user", "folder", "folder", "file",
                "plan", "revision", "", "a".repeat(64), Instant.now());
        var ref = new SharedDriveCatalog.PlanRef("plan", "Test", "folder", "file", "a".repeat(64),
                false, false, DriveRevisionDetails.UNKNOWN);
        assertTrue(SharedDriveCatalogDialog.canRegister(festival, source));
        assertFalse(SharedDriveCatalogDialog.canRegister(new SharedDriveCatalog.Festival("fest", "Festival", "folder",
                true, java.util.List.of(ref)), source));
    }

    @Test
    void staleWindowStopsBeforeDriveSignIn(@TempDir Path directory) throws Exception {
        var first = new PlanFileSession();
        var second = new PlanFileSession();
        var path = directory.resolve("test.pplan");
        first.save(new EventPlan("Algus"), path.toFile());
        second.load(path.toFile());
        first.save(new EventPlan("Teine seis"), path.toFile());
        var upload = new GoogleDrivePlanUpload(new GoogleDrivePlanImport());
        assertThrows(PlanFileSession.FileConflict.class, () -> upload.upload(path, second.currentHash(),
                "Algus", directory.resolve("client.json"), uri -> { throw new AssertionError(); }, ""));
    }

    @Test
    void retryAfterAccountChangeUsesTheStagingAccountAndOriginalBase() throws Exception {
        var source = new CloudPlanRevision("client", "first", "root", "festival", "base", "plan",
                "rev", "previous", "a".repeat(64), Instant.EPOCH);
        var staged = new GoogleDrivePlanUpload.Pending("new", "plan", "revision", "base",
                "attempt", "b".repeat(64), 42, "Test.pplan", "client", "second", "festival");
        var resumed = staged.resumeDestination(source);
        assertEquals("second", resumed.accountSub());
        assertEquals("first", source.accountSub());
        assertEquals(source, resumed.forAccount("first"));
        assertThrows(IOException.class, () -> staged.resumeDestination(new CloudPlanRevision(
                "other", "first", "root", "festival", "base", "plan", "rev", "", "a".repeat(64), Instant.EPOCH)));
    }

    @Test
    void firstUploadHasNoBaseAndKeepsItsDestinationAfterRestart() throws Exception {
        var mapper = new ObjectMapper();
        var pending = new GoogleDrivePlanUpload.Pending("first-file", "plan", "revision", "",
                "operation", "1".repeat(64), 42, "Test.pplan", "client", "account", "folder");
        var restored = mapper.readValue(mapper.writeValueAsBytes(pending), GoogleDrivePlanUpload.Pending.class);
        var destination = restored.firstUploadDestination();

        assertFalse(restored.properties().containsKey("pplan.baseFileId"));
        assertEquals("first-file", destination.fileId());
        assertEquals("folder", destination.festivalFolderId());
        assertEquals("account", destination.accountSub());
    }

    @Test
    void retryOnlyAcceptsTheExactStoredRevision() throws Exception {
        var json = new ObjectMapper();
        var staged = new GoogleDrivePlanUpload.Pending("new-id", "plan-id", "revision-id",
                "base-id", "attempt-id", "1".repeat(64), 42, "Test.pplan", "client", "account", "festival-id");
        var recovered = json.readValue(json.writeValueAsBytes(staged), GoogleDrivePlanUpload.Pending.class);
        assertEquals(staged, recovered);

        var stored = json.createObjectNode()
                .put("id", "new-id").put("size", "42").put("trashed", false)
                .put("sha256Checksum", "1".repeat(64));
        stored.putArray("parents").add("festival-id");
        stored.set("appProperties", json.valueToTree(recovered.properties()));
        assertTrue(recovered.matches(stored, "festival-id"));
        assertFalse(recovered.matches(stored, "another-festival"));

        var wrongProperties = new java.util.HashMap<>(recovered.properties());
        wrongProperties.put("pplan.operationId", "another-attempt");
        stored.set("appProperties", json.valueToTree(Map.copyOf(wrongProperties)));
        assertFalse(recovered.matches(stored, "festival-id"));

        stored.set("appProperties", json.valueToTree(recovered.properties()));
        stored.put("sha256Checksum", "2".repeat(64));
        assertFalse(recovered.matches(stored, "festival-id"));
    }
}
