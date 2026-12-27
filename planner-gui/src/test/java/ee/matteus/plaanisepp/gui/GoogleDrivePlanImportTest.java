package ee.matteus.plaanisepp.gui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GoogleDrivePlanImportTest {
    @TempDir
    Path directory;

    @Test
    void rejectsUnexpectedCallbackAndKeepsWaitingForGenuineCancellation() throws IOException {
        Path configuration = Files.writeString(directory.resolve("client.json"),
                """
                {"installed":{"client_id":"example-client","client_secret":"unused-test-value"}}
                """);

        IOException failure = assertThrows(IOException.class,
                () -> new GoogleDrivePlanImport().importPlan(configuration, authorization -> {
                    Map<String, String> parameters = parameters(authorization);
                    assertEquals("accounts.google.com", authorization.getHost());
                    assertEquals("https://www.googleapis.com/auth/drive.file", parameters.get("scope"));
                    assertEquals("S256", parameters.get("code_challenge_method"));
                    assertEquals("true", parameters.get("trigger_onepick"));
                    URI callback = URI.create(parameters.get("redirect_uri"));
                    assertEquals("127.0.0.1", callback.getHost());
                    assertEquals(400, callbackStatus(callback + "?state=wrong&code=fake&picked_file_ids=fake"));
                    assertEquals(400, callbackStatus(callback + "?state=" + parameters.get("state")
                            + "&error=access_denied"));
                }));

        assertTrue(failure.getMessage().contains("katkestati"));
    }

    @Test
    void openingRegisteredPlanOnlyRequestsSignIn() throws IOException {
        Path configuration = Files.writeString(directory.resolve("client.json"),
                """
                {"installed":{"client_id":"example-client","client_secret":"unused-test-value"}}
                """);
        var revision = new CloudPlanRevision("example-client", "test-account", "root", "festival",
                "registered-file", "plan", "revision", "", "0".repeat(64), Instant.EPOCH);
        var copy = new LocalPlanWorkingCopyRepository.WorkingCopy(java.util.UUID.randomUUID(),
                directory.resolve("registered.pplan"), revision, false);
        IOException failure = assertThrows(IOException.class,
                () -> new GoogleDrivePlanImport().openRegisteredPlan(configuration, authorization -> {
                    var parameters = parameters(authorization);
                    assertEquals("https://www.googleapis.com/auth/drive.file", parameters.get("scope"));
                    assertFalse(parameters.containsKey("trigger_onepick"));
                    assertFalse(parameters.containsKey("file_ids"));
                    assertEquals(400, callbackStatus(parameters.get("redirect_uri")
                            + "?state=" + parameters.get("state") + "&error=access_denied"));
                }, copy));
        assertTrue(failure.getMessage().contains("katkestati"));
    }

    @Test
    void liveSessionIsReusedOnlyForItsClientAndAccount() {
        Instant now = Instant.EPOCH;
        var session = new GoogleDrivePlanImport.Authorization("client", "account", "unused-token", "file",
                new GoogleDrivePlanImport.AccountInfo("Mari", "mari@example.com", now.plusSeconds(300)));
        assertTrue(session.canReuse("client", "account", now));
        assertFalse(session.canReuse("another-client", "account", now));
        assertFalse(session.canReuse("client", "another-account", now));
        assertFalse(session.canReuse("client", "account", now.plusSeconds(240)));
    }

    @Test
    void accountLabelPrefersTheNameAndHandlesMissingProfileFields() {
        assertEquals("Mari", new GoogleDrivePlanImport.AccountInfo("Mari", "mari@example.com", Instant.EPOCH).label());
        assertEquals("mari@example.com", new GoogleDrivePlanImport.AccountInfo("", "mari@example.com", Instant.EPOCH).label());
        assertEquals("Sisse logitud", new GoogleDrivePlanImport.AccountInfo("", "", Instant.EPOCH).label());
    }

    @Test
    void accountMenuShowsEachAvailableProfileFieldOnce() {
        assertEquals("Mari\nmari@example.com",
                new GoogleDrivePlanImport.AccountInfo("Mari", "mari@example.com", Instant.EPOCH).details());
        assertEquals("Mari", new GoogleDrivePlanImport.AccountInfo("Mari", "", Instant.EPOCH).details());
        assertEquals("mari@example.com", new GoogleDrivePlanImport.AccountInfo("", "mari@example.com", Instant.EPOCH).details());
        assertEquals("Sisse logitud", new GoogleDrivePlanImport.AccountInfo("", "", Instant.EPOCH).details());
    }

    @Test
    void accountSelectionOpensTheGoogleAccountPickerWithoutAFileOrCatalog() throws IOException {
        Path configuration = Files.writeString(directory.resolve("client.json"),
                """
                {"installed":{"client_id":"example-client","client_secret":"unused-test-value"}}
                """);
        var drive = new GoogleDrivePlanImport();
        IOException failure = assertThrows(IOException.class, () -> drive.chooseAccount(configuration, authorization -> {
            var parameters = parameters(authorization);
            assertEquals("select_account", parameters.get("prompt"));
            assertEquals("openid profile https://www.googleapis.com/auth/drive.file", parameters.get("scope"));
            assertFalse(parameters.containsKey("trigger_onepick"));
            assertFalse(parameters.containsKey("file_ids"));
            assertEquals(400, callbackStatus(parameters.get("redirect_uri") + "?state=" + parameters.get("state")
                    + "&error=access_denied"));
        }));
        assertTrue(failure.getMessage().contains("katkestati"));
        assertNull(drive.activeAccount(Instant.now()));
    }

    @Test
    void firstUploadPickerLetsTheUserChooseAFolder() throws IOException {
        Path configuration = Files.writeString(directory.resolve("client.json"),
                """
                {"installed":{"client_id":"example-client","client_secret":"unused-test-value"}}
                """);
        assertThrows(IOException.class,
                () -> new GoogleDrivePlanImport().chooseFestivalFolder(configuration, authorization -> {
                    var parameters = parameters(authorization);
                    assertEquals("https://www.googleapis.com/auth/drive.file", parameters.get("scope"));
                    assertEquals("true", parameters.get("trigger_onepick"));
                    assertEquals("true", parameters.get("allow_folder_selection"));
                    assertEquals("application/vnd.google-apps.folder", parameters.get("mimetypes"));
                    assertFalse(parameters.containsKey("file_ids"));
                    assertEquals(400, callbackStatus(parameters.get("redirect_uri")
                            + "?state=" + parameters.get("state") + "&error=access_denied"));
                }));
    }

    private static Map<String, String> parameters(URI authorization) {
        return Arrays.stream(authorization.getRawQuery().split("&"))
                .map(pair -> pair.split("=", 2))
                .collect(Collectors.toMap(pair -> pair[0],
                        pair -> URLDecoder.decode(pair[1], StandardCharsets.UTF_8)));
    }

    private static int callbackStatus(String url) {
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(5)).build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError(exception);
        }
    }
}
