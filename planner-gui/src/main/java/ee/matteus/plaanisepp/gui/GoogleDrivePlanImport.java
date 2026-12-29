package ee.matteus.plaanisepp.gui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.stream.Collectors;

final class GoogleDrivePlanImport {
    private final String driveAddress;
    private final URI tokenEndpoint;
    private final GoogleSessionStore store;
    private boolean remembered;
    private boolean connectionUnavailable;
    private boolean storageFailed;
    private static final String SCOPE = "openid profile https://www.googleapis.com/auth/drive.file";
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(45);
    static final int MAX_DOWNLOAD_BYTES = 110 * 1024 * 1024;
    private Authorization session;
    private String catalogIdToken;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    GoogleDrivePlanImport() {
        this(GoogleSessionStore.system(), URI.create("https://oauth2.googleapis.com/token"),
                "https://www.googleapis.com/drive/v3/");
    }

    GoogleDrivePlanImport(GoogleSessionStore store, URI tokenEndpoint, String driveAddress) {
        this.store = store;
        this.tokenEndpoint = tokenEndpoint;
        this.driveAddress = driveAddress;
    }

    boolean hasRememberedAccount() {
        return remembered;
    }

    boolean storageFailed() {
        return storageFailed;
    }

    void signOut() throws IOException, InterruptedException {
        clearSession();
        remembered = false;
        storageFailed = false;
        store.clear();
    }

    Path importPlan(Path configuration, Consumer<URI> openBrowser) throws IOException, InterruptedException {
        return download(authorize(configuration, openBrowser, null), null);
    }

    Path openRegisteredPlan(Path configuration, Consumer<URI> openBrowser,
                            LocalPlanWorkingCopyRepository.WorkingCopy copy)
            throws IOException, InterruptedException {
        return download(authorizeKnownPlan(configuration, openBrowser, copy.cloudRevision()), copy);
    }

    private void clearSession() {
        session = null;
        catalogIdToken = null;
        connectionUnavailable = false;
    }

    AccountInfo activeAccount(Instant now) {
        return session != null && session.identity().expiresAt().isAfter(now) ? session.identity() : null;
    }

    boolean canRetryConnection(Instant now) {
        return connectionUnavailable && (remembered || activeAccount(now) != null);
    }

    String accountStatus(Instant now) {
        if (canRetryConnection(now)) return "Ühendus puudub";
        var account = activeAccount(now);
        return account == null ? "Sisse logimata" : account.label();
    }

    // A background check must never start a browser sign-in.
    String cachedCatalogToken(Instant now) {
        return activeAccount(now.plusSeconds(60)) == null ? null : catalogIdToken;
    }

    void chooseAccount(Path configuration, Consumer<URI> openBrowser) throws IOException, InterruptedException {
        // Always show the account picker. The existing session survives a cancelled selection.
        authorize(configuration, openBrowser, null, false, null, true);
    }

    String signInToCatalog(Path configuration, Consumer<URI> openBrowser)
            throws IOException, InterruptedException {
        return signInToCatalog(configuration, openBrowser, null);
    }

    String signInToCatalog(Path configuration, Consumer<URI> openBrowser, CloudPlanRevision expected)
            throws IOException, InterruptedException {
        String client = required(json.readTree(configuration.toFile()).path("installed"), "client_id");
        Instant now = Instant.now();
        boolean matches = cachedCatalogToken(now) != null && session.clientId().equals(client)
                && (expected == null || session.canReuse(expected.connectionId(), expected.accountSub(), now));
        if (!matches && !restore(configuration, expected)) {
            authorize(configuration, openBrowser, expected, false, null, true);
        }
        return catalogIdToken;
    }

    Path openCatalogPlan(Path configuration, Consumer<URI> openBrowser, SharedDriveCatalog catalog,
                         SharedDriveCatalog.PlanRef reference)
            throws IOException, InterruptedException {
        var file = readCatalogPlan(configuration, openBrowser, catalog, reference);
        return LocalPlanWorkingCopyRepository.openDefault()
                .importWorkingCopy(ignored -> new ByteArrayInputStream(file.bytes()), file.revision()).localFile();
    }

    record Download(byte[] bytes, CloudPlanRevision revision) {}

    Download readCatalogPlan(Path configuration, Consumer<URI> openBrowser, SharedDriveCatalog catalog,
                             SharedDriveCatalog.PlanRef reference) throws IOException, InterruptedException {
        if (session == null) {
            throw new IOException("Logi esmalt ühisesse kataloogi sisse.");
        }
        var expected = new CloudPlanRevision(session.clientId(), session.account(), reference.folderId(),
                reference.folderId(), reference.fileId(), reference.planId(), reference.fileId(),
                "", reference.sha256(), Instant.now());
        if (reference.serviceRead()) {
            String token = signInToCatalog(configuration, openBrowser, expected);
            byte[] bytes = catalog.readRevision(token, expected, false);
            if (!HexFormat.of().formatHex(hash(bytes)).equals(reference.sha256())) {
                throw new IOException("Allalaaditud plaan ei vasta kataloogi kontrollsummale.");
            }
            return new Download(bytes, expected);
        }
        Authorization access = authorizeKnownPlan(configuration, openBrowser, expected);
        try {
            return readFile(access, expected);
        } catch (DriveRequestException exception) {
            if (exception.status() != 403 && exception.status() != 404) {
                throw exception;
            }
            return readFile(authorize(configuration, openBrowser, expected, true,
                    reference.fileId(), false), expected);
        }
    }

    DriveRevisionDetails verifyCatalogSource(CloudPlanRevision source) throws IOException, InterruptedException {
        if (session == null || !session.canReuse(source.connectionId(), source.accountSub(), Instant.now())) {
            throw new IOException("Registreerimiseks logi sisse sama kontoga, millega plaan Drive’ist avati.");
        }
        JsonNode metadata = readJson(get("files/" + source.fileId()
                + "?supportsAllDrives=true&fields=parents,sha256Checksum,trashed,isAppAuthorized,modifiedTime,lastModifyingUser(displayName)", session.token()));
        if (metadata.path("trashed").asBoolean() || !metadata.path("isAppAuthorized").asBoolean()
                || !source.festivalFolderId().equals(metadata.path("parents").path(0).asText())
                || !source.sourceSha256().equals(metadata.path("sha256Checksum").asText())) {
            throw new IOException("Drive’i fail või selle kontrollsumma on muutunud.");
        }
        return DriveRevisionDetails.fromDrive(metadata);
    }

    private Path download(Authorization access, LocalPlanWorkingCopyRepository.WorkingCopy copy)
            throws IOException, InterruptedException {
        var file = readFile(access, copy == null ? null : copy.cloudRevision());
        if (copy != null && Files.isRegularFile(copy.localFile()) && matchesLocalCopy(copy.localFile(), file.bytes())) {
            return copy.localFile();
        }
        return LocalPlanWorkingCopyRepository.openDefault()
                .importWorkingCopy(ignored -> new ByteArrayInputStream(file.bytes()),
                        copy == null ? file.revision() : copy.cloudRevision()).localFile();
    }

    private Download readFile(Authorization access, CloudPlanRevision catalogReference)
            throws IOException, InterruptedException {
        String token = access.token();
        String file = "files/" + access.selectedId();
        JsonNode metadata = readJson(get(file + "?" + form(Map.of("supportsAllDrives", "true", "fields",
                "name,parents,size,sha256Checksum,appProperties,isAppAuthorized,capabilities(canDownload)")), token));
        if (!metadata.path("name").asText().toLowerCase(Locale.ROOT).endsWith(".pplan")
                || !metadata.path("isAppAuthorized").asBoolean()
                || !metadata.path("capabilities").path("canDownload").asBoolean()) {
            throw new IOException("Vali allalaadimiseks lubatud .pplan fail.");
        }
        String parent = metadata.path("parents").path(0).asText("");
        long size = metadata.path("size").asLong(-1);
        if (parent.isBlank() || size <= 0 || size > MAX_DOWNLOAD_BYTES) {
            throw new IOException("Failil puudub festivalikaust või selle suurus ei sobi importimiseks.");
        }
        byte[] bytes;
        var response = send(get(file + "?alt=media&supportsAllDrives=true", token),
                HttpResponse.BodyHandlers.ofInputStream());
        try (var input = response.body()) {
            checkStatus(response.statusCode());
            bytes = input.readNBytes((int) size + 1);
        }
        String digest = HexFormat.of().formatHex(hash(bytes));
        if (bytes.length != size || !digest.equals(metadata.path("sha256Checksum").asText(digest))) {
            throw new IOException("Allalaaditud plaan ei vasta Drive’is kontrollitud versioonile.");
        }
        if (catalogReference != null && (!parent.equals(catalogReference.festivalFolderId())
                || !digest.equals(catalogReference.sourceSha256()))) {
            throw new IOException("Drive’i fail ei vasta kataloogis registreeritud versioonile.");
        }
        JsonNode properties = metadata.path("appProperties");
        // A Picker import is scoped to the selected file and its immediate parent.
        var revision = new CloudPlanRevision(access.clientId(), access.account(), parent, parent,
                access.selectedId(), catalogReference == null
                        ? properties.path("pplan.planId").asText(access.selectedId()) : catalogReference.planId(),
                properties.path("pplan.revisionId").asText(access.selectedId()),
                properties.path("pplan.baseFileId").asText(""), digest, Instant.now());
        return new Download(bytes, revision);
    }

    private static boolean matchesLocalCopy(Path file, byte[] contents) throws IOException {
        if (Files.size(file) != contents.length) {
            return false;
        }
        try (var input = new BufferedInputStream(Files.newInputStream(file))) {
            for (byte value : contents) {
                if (input.read() != Byte.toUnsignedInt(value)) {
                    return false;
                }
            }
            return input.read() == -1;
        }
    }

    Authorization authorize(Path configuration, Consumer<URI> openBrowser, CloudPlanRevision source)
            throws IOException, InterruptedException {
        return authorize(configuration, openBrowser, source, true);
    }

    Authorization chooseFestivalFolder(Path configuration, Consumer<URI> openBrowser)
            throws IOException, InterruptedException {
        return authorize(configuration, openBrowser, null, true, null, false, "");
    }

    String driveAccount(String catalogToken) throws IOException {
        // Drive permission IDs and Google ID token subjects are different identifiers.
        if (session == null || !catalogToken.equals(catalogIdToken)) {
            throw new IOException("Google’i konto on vahetunud. Ava tiimi plaanid uuesti.");
        }
        return session.account();
    }

    Authorization festivalAccess(Path configuration, Consumer<URI> openBrowser, String folderId, String expectedAccount,
                                 boolean requestPermission) throws IOException, InterruptedException {
        signInToCatalog(configuration, openBrowser);
        if (!session.account().equals(expectedAccount)) throw new IOException("Tiimi konto on vahetunud. Ava tiimi plaanid uuesti.");
        if (!requestPermission) return session;
        return authorize(configuration, openBrowser, null, true, null, false, folderId);
    }

    CloudPlanRevision uploadDestination(Path configuration, Consumer<URI> openBrowser,
                                        CloudPlanRevision source, String catalogAddress)
            throws IOException, InterruptedException {
        if (catalogAddress.isBlank() || session != null
                && session.canReuse(source.connectionId(), source.accountSub(), Instant.now())) {
            return source;
        }
        String token = signInToCatalog(configuration, openBrowser);
        if (!session.clientId().equals(source.connectionId())) {
            throw new IOException("Vali sama Google’i kliendi seadistus, millega see plaan imporditi.");
        }
        if (session.account().equals(source.accountSub())) {
            return source;
        }
        new SharedDriveCatalog(catalogAddress).requireActiveEditor(token, source);
        return source.forAccount(session.account());
    }

    Authorization authorizeKnownPlan(Path configuration, Consumer<URI> openBrowser, CloudPlanRevision source)
            throws IOException, InterruptedException {
        return authorize(configuration, openBrowser, source, false);
    }

    private Authorization authorize(Path configuration, Consumer<URI> openBrowser, CloudPlanRevision source,
                                    boolean usePicker) throws IOException, InterruptedException {
        return authorize(configuration, openBrowser, source, usePicker, null, false);
    }

    private Authorization authorize(Path configuration, Consumer<URI> openBrowser, CloudPlanRevision source,
                                    boolean usePicker, String targetFile, boolean catalogSignIn)
            throws IOException, InterruptedException {
        return authorize(configuration, openBrowser, source, usePicker, targetFile, catalogSignIn, null);
    }

    private Authorization authorize(Path configuration, Consumer<URI> openBrowser, CloudPlanRevision source,
                                    boolean usePicker, String targetFile, boolean catalogSignIn, String selectedFolder)
            throws IOException, InterruptedException {
        if (!usePicker && source != null && !source.fileId().matches("[A-Za-z0-9_-]+")) {
            throw new IOException("Registris olev Drive’i faili ID ei ole korrektne.");
        }
        JsonNode client = json.readTree(configuration.toFile()).path("installed");
        String clientId = required(client, "client_id");
        String clientSecret = required(client, "client_secret");
        if (source != null && !source.connectionId().equals(clientId)) {
            throw new IOException("Vali sama Google’i kliendi seadistus, millega see plaan imporditi.");
        }
        if (!usePicker && !catalogSignIn && source != null) {
            if (session == null || !session.canReuse(clientId, source.accountSub(), Instant.now())) {
                restore(configuration, source);
            }
            if (session != null && session.canReuse(clientId, source.accountSub(), Instant.now())) {
                return new Authorization(clientId, session.account(), session.token(), source.fileId(), session.identity());
            }
        }
        var parameters = new HashMap<String, String>();
        String verifier = randomToken();
        String state = randomToken();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var selection = new CompletableFuture<Selection>();
        String redirect = "http://127.0.0.1:" + server.getAddress().getPort() + "/callback";
        server.createContext("/callback", exchange -> {
            try (exchange) {
                Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
                boolean valid = exchange.getRequestMethod().equals("GET")
                        && exchange.getRequestURI().getPath().equals("/callback")
                        && state.equals(query.get("state"));
                String code = query.getOrDefault("code", "");
                String fileId = query.getOrDefault("picked_file_ids", "");
                boolean selected = valid && !code.isBlank() && (!usePicker || fileId.matches("[A-Za-z0-9_-]+"));
                String message = selected
                        ? "Google’i kinnitus vastu võetud. Naase Plaaniseppa."
                        : "Google’i toimingut ei õnnestunud lõpetada.";
                byte[] body = message.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
                exchange.getResponseHeaders().set("Cache-Control", "no-store");
                exchange.getResponseHeaders().set("Referrer-Policy", "no-referrer");
                exchange.sendResponseHeaders(selected ? 200 : 400, body.length);
                exchange.getResponseBody().write(body);
                if (selected) {
                    selection.complete(new Selection(code, usePicker ? fileId : source == null ? "" : source.fileId()));
                } else if (valid) {
                    selection.completeExceptionally(new IOException("Google’i toiming katkestati."));
                }
            }
        });
        Selection picked;
        try {
            server.start();
            parameters.putAll(Map.of("client_id", clientId, "redirect_uri", redirect, "response_type", "code",
                    "scope", SCOPE, "state", state, "code_challenge", base64(hash(verifier.getBytes(StandardCharsets.US_ASCII))),
                    "code_challenge_method", "S256", "prompt", "consent select_account"));
            parameters.put("access_type", "offline");
            if (usePicker) {
                parameters.put("trigger_onepick", "true");
            }
            if (targetFile != null) {
                parameters.put("file_ids", targetFile);
            } else if (usePicker && (source != null || selectedFolder != null)) {
                parameters.put("allow_folder_selection", "true");
                parameters.put("mimetypes", "application/vnd.google-apps.folder");
                if (source != null) {
                    parameters.put("file_ids", source.festivalFolderId());
                } else if (!selectedFolder.isBlank()) {
                    parameters.put("file_ids", selectedFolder);
                }
            }
            openBrowser.accept(URI.create("https://accounts.google.com/o/oauth2/v2/auth?" + form(parameters)));
            picked = selection.get(5, TimeUnit.MINUTES);
        } catch (TimeoutException exception) {
            throw new IOException("Google’i toimingu aeg sai täis.");
        } catch (ExecutionException exception) {
            throw new IOException(exception.getCause().getMessage());
        } finally {
            server.stop(0);
        }

        JsonNode credentials = readJson(tokenRequest(Map.of("client_id", clientId, "client_secret", clientSecret,
                "redirect_uri", redirect, "code", picked.code(), "code_verifier", verifier, "grant_type", "authorization_code")));
        if (targetFile != null && !targetFile.equals(picked.fileId())) {
            throw new IOException("Vali kataloogis avatud plaanifail.");
        }
        if (targetFile == null && usePicker && source != null && !source.festivalFolderId().equals(picked.fileId())) {
            throw new IOException("Vali plaani algne festivalikaust.");
        }
        String account = source == null ? null : source.accountSub();
        if (selectedFolder != null && !selectedFolder.isBlank()) {
            if (!selectedFolder.equals(picked.fileId())) {
                throw new IOException("Vali tiimi kataloogis valitud festivali Drive’i kaust.");
            }
            account = session.account();
        }
        var result = accept(clientId, credentials, picked.fileId(), account);
        remember(result, credentials.path("refresh_token").asText(""));
        return result;
    }

    private HttpRequest tokenRequest(Map<String, String> fields) {
        return HttpRequest.newBuilder(tokenEndpoint).timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form(fields))).build();
    }

    boolean retryConnection(Path configuration) throws IOException, InterruptedException {
        if (!canRetryConnection(Instant.now())) return false;
        if (remembered) return restore(configuration);
        // A session-only login can still check Drive until its access token expires.
        readJson(get("about?fields=user(permissionId)", session.token()));
        return true;
    }

    // Never open a browser from startup or a timer. Only an explicit cloud action may do that.
    boolean restore(Path configuration) throws IOException, InterruptedException {
        return restore(configuration, null);
    }

    private boolean restore(Path configuration, CloudPlanRevision expected) throws IOException, InterruptedException {
        JsonNode client = json.readTree(configuration.toFile()).path("installed");
        String clientId = required(client, "client_id");
        String saved;
        try {
            saved = store.load();
        } catch (IOException unavailable) {
            return false;
        }
        if (saved.isBlank()) {
            remembered = false;
            return false;
        }
        String[] parts = saved.split(":", 3);
        if (parts.length != 3 || !clientId.equals(parts[0]) || parts[1].isBlank() || parts[2].isBlank()) return false;
        String account = parts[1];
        if (expected != null && (!clientId.equals(expected.connectionId()) || !account.equals(expected.accountSub()))) return false;
        // A second window may have selected a different account since this window signed in.
        if (session != null && (!session.clientId().equals(clientId) || !session.account().equals(account))) return false;
        remembered = true;
        var request = tokenRequest(Map.of("client_id", clientId, "client_secret", required(client, "client_secret"),
                "grant_type", "refresh_token", "refresh_token", parts[2]));
        var response = send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            if (response.statusCode() == 400 && "invalid_grant".equals(json.readTree(response.body()).path("error").asText())) {
                signOut();
                return false;
            }
            throw new IOException("Google’i seanssi ei saanud uuendada. Proovi hiljem uuesti.");
        }
        JsonNode credentials = json.readTree(response.body());
        var result = accept(clientId, credentials, "", account);
        if (credentials.hasNonNull("refresh_token")) remember(result, credentials.path("refresh_token").asText());
        return true;
    }

    private void remember(Authorization authorization, String refresh) throws InterruptedException {
        try {
            if (refresh.isBlank()) {
                store.clear();
            } else {
                store.save(authorization.clientId() + ":" + authorization.account() + ":" + refresh);
            }
            remembered = !refresh.isBlank();
            storageFailed = !remembered;
        } catch (IOException unavailable) {
            remembered = false;
            storageFailed = true;
        }
    }

    private Authorization accept(String clientId, JsonNode credentials, String selectedId, String expectedAccount)
            throws IOException, InterruptedException {
        String token = required(credentials, "access_token");
        String idToken = required(credentials, "id_token");
        JsonNode user = readJson(get("about?fields=user(permissionId,displayName,emailAddress)", token)).path("user");
        String account = required(user, "permissionId");
        if (expectedAccount != null && !expectedAccount.equals(account)) {
            throw new IOException("Vali sama Google’i konto, millega plaan imporditi.");
        }
        long lifetime = Math.clamp(credentials.path("expires_in").asLong(), 0, 3600);
        var identity = new AccountInfo(user.path("displayName").asText("").strip(),
                user.path("emailAddress").asText("").strip(), Instant.now().plusSeconds(lifetime));
        catalogIdToken = idToken;
        session = new Authorization(clientId, account, token, selectedId, identity);
        return session;
    }

    record AccountInfo(String name, String email, Instant expiresAt) {
        String label() {
            if (!name.isBlank()) return name;
            return email.isBlank() ? "Sisse logitud" : email;
        }

        String details() {
            return name.isBlank() || email.isBlank() ? label() : name + "\n" + email;
        }
    }

    record Authorization(String clientId, String account, String token, String selectedId, AccountInfo identity) {
        boolean canReuse(String expectedClient, String expectedAccount, Instant now) {
            return clientId.equals(expectedClient) && account.equals(expectedAccount)
                    && identity.expiresAt().isAfter(now.plusSeconds(60));
        }

        @Override
        public String toString() {
            return "Google Drive authorization";
        }
    }

    HttpRequest get(String path, String token) {
        return HttpRequest.newBuilder(URI.create(driveAddress + path)).timeout(REQUEST_TIMEOUT)
                .header("Authorization", "Bearer " + token).build();
    }

    private <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler)
            throws IOException, InterruptedException {
        try {
            var response = http.send(request, handler);
            // An HTTP error still means that Google responded.
            connectionUnavailable = false;
            return response;
        } catch (java.net.SocketException | java.net.UnknownHostException | java.net.http.HttpTimeoutException failure) {
            connectionUnavailable = true;
            throw new IOException("Ühendus puudub. Kontrolli internetiühendust ja proovi uuesti.", failure);
        }
    }

    JsonNode readJson(HttpRequest request) throws IOException, InterruptedException {
        var response = send(request, HttpResponse.BodyHandlers.ofString());
        checkStatus(response.statusCode());
        return json.readTree(response.body());
    }

    private void checkStatus(int status) throws IOException {
        if (status == 401) {
            clearSession();
        }
        if (status != 200) {
            throw new DriveRequestException(status);
        }
    }

    static final class DriveRequestException extends IOException {
        private final int status;

        DriveRequestException(int status) {
            super("Google’i päring ebaõnnestus (HTTP " + status + ").");
            this.status = status;
        }

        int status() {
            return status;
        }
    }

    private static String required(JsonNode node, String key) throws IOException {
        String value = node.path(key).asText("");
        if (value.isBlank()) {
            throw new IOException("Google’i seadistusest või vastusest puudub vajalik väli: " + key);
        }
        return value;
    }

    private static Map<String, String> parseQuery(String raw) {
        var result = new HashMap<String, String>();
        if (raw != null) {
            for (String pair : raw.split("&")) {
                String[] parts = pair.split("=", 2);
                if (parts.length == 2) {
                    result.put(URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
                            URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
                }
            }
        }
        return result;
    }

    private static String form(Map<String, String> values) {
        return values.entrySet().stream().map(entry -> URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8)
                + "=" + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8)).collect(Collectors.joining("&"));
    }

    private static String randomToken() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return base64(bytes);
    }

    private static String base64(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static byte[] hash(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private record Selection(String code, String fileId) {
    }
}
