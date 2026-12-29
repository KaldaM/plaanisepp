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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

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
                    assertEquals("openid profile https://www.googleapis.com/auth/drive.file", parameters.get("scope"));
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
                () -> new GoogleDrivePlanImport(new MemoryStore(), URI.create("https://unused.invalid"), "https://unused.invalid/").openRegisteredPlan(configuration, authorization -> {
                    var parameters = parameters(authorization);
                    assertEquals("openid profile https://www.googleapis.com/auth/drive.file", parameters.get("scope"));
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
            assertEquals("consent select_account", parameters.get("prompt"));
            assertEquals("offline", parameters.get("access_type"));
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
                    assertEquals("openid profile https://www.googleapis.com/auth/drive.file", parameters.get("scope"));
                    assertEquals("true", parameters.get("trigger_onepick"));
                    assertEquals("true", parameters.get("allow_folder_selection"));
                    assertEquals("application/vnd.google-apps.folder", parameters.get("mimetypes"));
                    assertFalse(parameters.containsKey("file_ids"));
                    assertEquals(400, callbackStatus(parameters.get("redirect_uri")
                            + "?state=" + parameters.get("state") + "&error=access_denied"));
                }));
    }

    private static final class MemoryStore implements GoogleSessionStore {
        String saved = "";
        boolean unavailable;

        @Override public String load() { return saved; }
        @Override public void save(String value) throws IOException {
            if (unavailable) throw new IOException("locked");
            saved = value;
        }
        @Override public void clear() { saved = ""; }
    }

    private final MemoryStore store = new MemoryStore();
    private final java.util.List<String> grants = new java.util.concurrent.CopyOnWriteArrayList<>();
    private com.sun.net.httpserver.HttpServer server;
    private Path config;
    private String account = "account-A";
    private int refreshStatus = 200;

    private GoogleDrivePlanImport restart() {
        var address = "http://127.0.0.1:" + server.getAddress().getPort();
        return new GoogleDrivePlanImport(store, URI.create(address + "/token"), address + "/");
    }

    private void startGoogle() throws IOException {
        startGoogle(0);
    }

    private void startGoogle(int port) throws IOException {
        config = Files.writeString(directory.resolve("oauth.json"),
                "{\"installed\":{\"client_id\":\"client\",\"client_secret\":\"secret\"}}");
        server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/token", exchange -> {
            try (exchange) {
                var fields = parameters(URI.create("http://localhost/?" +
                        new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
                grants.add(fields.get("grant_type"));
                boolean refresh = fields.get("grant_type").equals("refresh_token");
                int status = refresh ? refreshStatus : 200;
                if (refresh && !("refresh-" + account).equals(fields.get("refresh_token"))) status = 400;
                String response = status == 200
                        ? "{\"access_token\":\"access\",\"id_token\":\"id-" + grants.size() + "\",\"expires_in\":3600"
                            + (refresh ? "}" : ",\"refresh_token\":\"refresh-" + account + "\"}")
                        : "{\"error\":\"invalid_grant\"}";
                exchange.sendResponseHeaders(status, response.length());
                exchange.getResponseBody().write(response.getBytes(StandardCharsets.UTF_8));
            }
        });
        server.createContext("/about", exchange -> {
            try (exchange) {
                String body = "{\"user\":{\"permissionId\":\"" + account + "\",\"displayName\":\"Mari\"}}";
                exchange.sendResponseHeaders(200, body.length());
                exchange.getResponseBody().write(body.getBytes(StandardCharsets.UTF_8));
            }
        });
        server.start();
    }

    @org.junit.jupiter.api.AfterEach
    void stopGoogle() {
        if (server != null) server.stop(0);
    }

    private void approve(URI uri) {
        var fields = parameters(uri);
        assertEquals("offline", fields.get("access_type"));
        assertEquals(200, callbackStatus(fields.get("redirect_uri") + "?state=" + fields.get("state") + "&code=test"));
    }

    @Test
    void teamFolderReusesSessionAndRestrictsPickerToFestival() throws Exception {
        startGoogle();
        var drive = restart();
        drive.chooseAccount(config, this::approve);
        assertEquals(account, drive.driveAccount("id-1"));
        assertThrows(IOException.class, () -> drive.driveAccount("stale"));
        var grant = drive.festivalAccess(config, uri -> fail("Unexpected picker"), "festival", account, false);
        assertEquals(account, grant.account());
        assertThrows(IOException.class, () -> drive.festivalAccess(config, uri -> fail("Unexpected picker"),
                "festival", "other", false));
        var error = assertThrows(IOException.class, () -> drive.festivalAccess(config, uri -> {
            var fields = parameters(uri);
            assertEquals("festival", fields.get("file_ids"));
            assertEquals("true", fields.get("allow_folder_selection"));
            assertEquals(200, callbackStatus(fields.get("redirect_uri") + "?state=" + fields.get("state")
                    + "&code=test&picked_file_ids=other"));
        }, "festival", account, true));
        assertTrue(error.getMessage().contains("festivali"));
    }

    @Test
    void restartRefreshesBothTokensAndLogoutForgetsTheAccount() throws Exception {
        startGoogle();
        var first = restart();
        first.chooseAccount(config, this::approve);
        assertEquals("client:account-A:refresh-account-A", store.saved);
        var next = restart();
        assertTrue(next.restore(config));
        assertEquals("Mari", next.activeAccount(Instant.now()).label());
        assertEquals("id-2", next.signInToCatalog(config, uri -> fail("Unexpected browser")));
        var plan = new CloudPlanRevision("client", account, "folder", "folder", "file", "plan",
                "file", "", "a".repeat(64), Instant.now());
        assertEquals("file", next.authorizeKnownPlan(config, uri -> fail("Unexpected picker"), plan).selectedId());
        assertEquals(java.util.List.of("authorization_code", "refresh_token"), grants);
        next.signOut();
        assertNull(next.activeAccount(Instant.now()));
        assertNull(next.cachedCatalogToken(Instant.now()));
        assertFalse(restart().restore(config));
    }

    @Test
    void cancellationPreservesPreviousLoginAndSuccessfulSwitchReplacesIt() throws Exception {
        startGoogle();
        var drive = restart();
        drive.chooseAccount(config, this::approve);
        assertThrows(IOException.class, () -> drive.chooseAccount(config, uri -> {
            var fields = parameters(uri);
            callbackStatus(fields.get("redirect_uri") + "?state=" + fields.get("state") + "&error=access_denied");
        }));
        assertEquals("id-1", drive.cachedCatalogToken(Instant.now()));
        assertEquals("client:account-A:refresh-account-A", store.saved);
        account = "account-B";
        drive.chooseAccount(config, this::approve);
        assertEquals("client:account-B:refresh-account-B", store.saved);
        assertFalse(restart().restore(Files.writeString(directory.resolve("other.json"),
                "{\"installed\":{\"client_id\":\"different\"}}")));
        var next = restart();
        assertEquals("id-3", next.signInToCatalog(config, uri -> fail("Unexpected picker")));
        assertEquals("account-B", next.authorizeKnownPlan(config, uri -> fail("Unexpected picker"),
                new CloudPlanRevision("client", account, "f", "f", "file", "plan", "file", "",
                        "a".repeat(64), Instant.now())).account());
    }

    @Test
    void anotherWindowCannotSilentlySwitchTheCurrentAccount() throws Exception {
        startGoogle();
        var first = restart();
        first.chooseAccount(config, this::approve);
        account = "account-B";
        restart().chooseAccount(config, this::approve);
        assertFalse(first.restore(config));
        assertEquals("id-1", first.cachedCatalogToken(Instant.now()));
        assertEquals(2, grants.size());
        assertTrue(restart().restore(config));
    }

    @Test
    void aMismatchedDriveIdentityIsNotAccepted() throws Exception {
        startGoogle();
        store.saved = "client:wrong-account:refresh-account-A";
        var drive = restart();
        assertThrows(IOException.class, () -> drive.restore(config));
        assertNull(drive.activeAccount(Instant.now()));
        assertNull(drive.cachedCatalogToken(Instant.now()));
    }

    @Test
    void offlineRefreshKeepsTheAccountAndRecoversOnTheNextCloudAction() throws Exception {
        startGoogle();
        var drive = restart();
        drive.chooseAccount(config, this::approve);
        var next = restart();
        int port = server.getAddress().getPort();
        server.stop(0);
        server = null;
        Instant afterExpiry = Instant.now().plusSeconds(3700);
        assertThrows(IOException.class, () -> drive.restore(config));
        assertEquals("Ühendus puudub", drive.accountStatus(afterExpiry));
        assertNull(drive.cachedCatalogToken(afterExpiry));
        assertThrows(IOException.class, () -> next.restore(config));
        assertEquals("Ühendus puudub", next.accountStatus(Instant.now()));
        startGoogle(port);
        assertEquals("id-2", next.signInToCatalog(config, uri -> fail("Unexpected browser")));
        assertEquals("Mari", next.accountStatus(Instant.now()));
        next.signOut();
        assertEquals("Sisse logimata", next.accountStatus(Instant.now()));
    }

    @Test
    void manualRetryCanFailAgainThenRestoreWithoutOpeningAPlan() throws Exception {
        startGoogle();
        restart().chooseAccount(config, this::approve);
        var drive = restart();
        assertFalse(drive.canRetryConnection(Instant.now()));
        int port = server.getAddress().getPort();
        server.stop(0);
        server = null;
        assertThrows(IOException.class, () -> drive.restore(config));
        assertTrue(drive.canRetryConnection(Instant.now()));
        assertThrows(IOException.class, () -> drive.retryConnection(config));
        assertTrue(drive.canRetryConnection(Instant.now()));
        startGoogle(port);
        assertTrue(drive.retryConnection(config));
        assertEquals("Mari", drive.accountStatus(Instant.now()));
        assertEquals("id-2", drive.cachedCatalogToken(Instant.now()));
        assertFalse(drive.canRetryConnection(Instant.now()));
        assertFalse(drive.retryConnection(config));
        assertEquals(2, grants.size());
    }

    @Test
    void sessionOnlyRetryChecksDriveWithoutSelectingAnAccount() throws Exception {
        startGoogle();
        store.unavailable = true;
        var drive = restart();
        drive.chooseAccount(config, this::approve);
        int port = server.getAddress().getPort();
        server.stop(0);
        server = null;
        assertThrows(IOException.class, () -> drive.readJson(drive.get("about", "access")));
        assertTrue(drive.canRetryConnection(Instant.now()));
        assertFalse(drive.canRetryConnection(Instant.now().plusSeconds(3700)));
        startGoogle(port);
        assertTrue(drive.retryConnection(config));
        assertFalse(drive.canRetryConnection(Instant.now()));
        assertEquals("id-1", drive.cachedCatalogToken(Instant.now()));
        assertEquals(1, grants.size());
    }

    @Test
    void temporaryFailureKeepsTheGrantButRevocationClearsIt() throws Exception {
        startGoogle();
        restart().chooseAccount(config, this::approve);
        refreshStatus = 503;
        var drive = restart();
        assertThrows(IOException.class, () -> drive.restore(config));
        assertNotEquals("Ühendus puudub", drive.accountStatus(Instant.now()));
        assertFalse(store.saved.isEmpty());
        refreshStatus = 400;
        assertFalse(drive.restore(config));
        assertEquals("Sisse logimata", drive.accountStatus(Instant.now()));
        assertTrue(store.saved.isEmpty());
    }

    @Test
    void unavailableVaultStillAllowsSessionOnlyUse() throws Exception {
        startGoogle();
        store.unavailable = true;
        var drive = restart();
        drive.chooseAccount(config, this::approve);
        assertTrue(drive.storageFailed());
        assertEquals("id-1", drive.cachedCatalogToken(Instant.now()));
        assertFalse(restart().restore(config));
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
