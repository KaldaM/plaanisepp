package ee.matteus.plaanisepp.gui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ee.matteus.plaanisepp.core.service.PlanFileService;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

final class GoogleDrivePlanUpload {
    private static final String MIME = "application/vnd.plaanisepp.pplan";
    private static final String FILE_FIELDS =
            "supportsAllDrives=true&fields=id,parents,size,sha256Checksum,appProperties,trashed";
    private final ObjectMapper json = new ObjectMapper();
    private final GoogleDrivePlanImport drive;

    GoogleDrivePlanUpload(GoogleDrivePlanImport drive) {
        this.drive = drive;
    }

    enum Outcome { SENT, ALREADY_CURRENT, OLDER_SNAPSHOT_SENT }

    Outcome upload(Path file, String planName, Path configuration, Consumer<URI> openBrowser)
            throws IOException, InterruptedException {
        Path lockPath = sibling(file, ".upload.lock");
        try (var channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var lock = channel.tryLock()) {
            if (lock == null) {
                throw new IOException("Seda töökoopiat saadetakse juba pilve.");
            }
            return uploadLocked(file, planName, configuration, openBrowser);
        } catch (OverlappingFileLockException exception) {
            throw new IOException("Seda töökoopiat saadetakse juba pilve.");
        }
    }

    private Outcome uploadLocked(Path file, String planName, Path configuration, Consumer<URI> openBrowser)
            throws IOException, InterruptedException {
        var repository = LocalPlanWorkingCopyRepository.openDefault();
        var copy = repository.workingCopies().stream()
                .filter(entry -> entry.localFile().equals(file) && entry.cloudRevision() != null)
                .findFirst().orElseThrow(() -> new IOException("Ava esmalt Google Drive’ist imporditud töökoopia."));
        CloudPlanRevision source = copy.cloudRevision();
        Path journal = sibling(file, ".upload.json");
        Path snapshot = sibling(file, ".upload.pplan");
        Pending pending = Files.exists(journal) ? json.readValue(journal.toFile(), Pending.class) : null;
        if (pending != null && source.fileId().equals(pending.fileId())) {
            clearPending(journal, snapshot);
            pending = null;
        }
        String localHash = checksum(file);
        if (pending == null && localHash.equals(source.sourceSha256())) {
            return Outcome.ALREADY_CURRENT;
        }
        if (pending != null && (!pending.baseFileId().equals(source.fileId())
                || !checksum(snapshot).equals(pending.sha256()) || Files.size(snapshot) != pending.size())) {
            throw new IOException("Pooleli jäänud pilvesaatmise andmed ei klapi töökoopia alusversiooniga.");
        }

        var access = drive.authorizeKnownPlan(configuration, openBrowser, source);
        String parent = source.festivalFolderId();
        JsonNode folder = null;
        try {
            folder = readFestivalFolder(parent, access.token());
        } catch (GoogleDrivePlanImport.DriveRequestException exception) {
            if (exception.status() != 403 && exception.status() != 404) {
                throw exception;
            }
        }
        if (folder == null || !folder.path("isAppAuthorized").asBoolean()) {
            access = drive.authorize(configuration, openBrowser, source);
            folder = readFestivalFolder(parent, access.token());
        }
        if (!folder.path("isAppAuthorized").asBoolean()
                || !folder.path("mimeType").asText().equals("application/vnd.google-apps.folder")
                || folder.path("trashed").asBoolean()
                || !folder.path("capabilities").path("canAddChildren").asBoolean()) {
            throw new IOException("Selle kontoga ei saa festivalikausta faile lisada.");
        }
        if (pending == null) {
            pending = stage(file, planName, journal, snapshot, source, access.token());
        }
        try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()) {
            var stored = getRevision(client, pending.fileId(), access.token());
            if (stored.statusCode() == 404) {
                createRevision(client, pending, snapshot, parent, access.token());
                stored = getRevision(client, pending.fileId(), access.token());
            }
            if (stored.statusCode() != 200) {
                throw httpFailure(stored.statusCode());
            }
            if (!pending.matches(json.readTree(stored.body()), parent)) {
                throw new IOException("Drive’i versiooni kontroll ebaõnnestus. Kohalik töö säilis.");
            }
        }
        repository.confirmUpload(copy, new CloudPlanRevision(source.connectionId(), source.accountSub(),
                source.rootFolderId(), parent, pending.fileId(), pending.planId(), pending.revisionId(),
                pending.baseFileId(), pending.sha256(), Instant.now()));
        clearPending(journal, snapshot);
        return pending.sha256().equals(checksum(file)) ? Outcome.SENT : Outcome.OLDER_SNAPSHOT_SENT;
    }

    private JsonNode readFestivalFolder(String parent, String token) throws IOException, InterruptedException {
        if (!parent.matches("[A-Za-z0-9_-]+")) {
            throw new IOException("Registris olev festivalikausta ID ei ole korrektne.");
        }
        return drive.readJson(drive.get("files/" + parent
                + "?supportsAllDrives=true&fields=mimeType,trashed,isAppAuthorized,capabilities(canAddChildren)", token));
    }

    private Pending stage(Path file, String name, Path journal, Path snapshot, CloudPlanRevision source, String token)
            throws IOException, InterruptedException {
        JsonNode base = drive.readJson(drive.get("files/" + source.fileId() + "?" + FILE_FIELDS, token));
        if (base.path("trashed").asBoolean() || !base.path("parents").path(0).asText().equals(source.festivalFolderId())
                || !base.path("sha256Checksum").asText().equals(source.sourceSha256())) {
            throw new IOException("Drive’i alusfail on muutunud või teisaldatud. Ava selle praegune versioon eraldi.");
        }
        String fileId = drive.readJson(drive.get("files/generateIds?count=1&space=drive", token))
                .path("ids").path(0).asText();
        if (!fileId.matches("[A-Za-z0-9_-]+")) {
            throw new IOException("Drive ei tagastanud uue versiooni ID-d.");
        }
        Files.copy(file, snapshot, StandardCopyOption.REPLACE_EXISTING);
        String revisionId = UUID.randomUUID().toString();
        String planId = source.planId().equals(source.fileId())
                ? UUID.nameUUIDFromBytes(("plaanisepp:drive:" + source.fileId()).getBytes(StandardCharsets.UTF_8)).toString()
                : source.planId();
        String label = name.replaceAll("[\\p{Cntrl}/\\\\]", " ").strip();
        if (label.isBlank()) {
            label = "Plaan";
        }
        Pending pending = new Pending(fileId, planId, revisionId, source.fileId(), UUID.randomUUID().toString(),
                checksum(snapshot), Files.size(snapshot), label + " — " + revisionId + ".pplan");
        Path temporary = Files.createTempFile(journal.getParent(), ".upload-", ".tmp");
        try {
            json.writeValue(temporary.toFile(), pending);
            Files.move(temporary, journal, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
        return pending;
    }

    private HttpResponse<String> getRevision(HttpClient client, String id, String token)
            throws IOException, InterruptedException {
        return client.send(drive.get("files/" + id + "?" + FILE_FIELDS, token), HttpResponse.BodyHandlers.ofString());
    }

    private void createRevision(HttpClient client, Pending pending, Path snapshot, String parent, String token)
            throws IOException, InterruptedException {
        String boundary = "plaanisepp-" + UUID.randomUUID();
        String metadata = json.writeValueAsString(Map.of("id", pending.fileId(), "name", pending.name(),
                "parents", new String[]{parent}, "mimeType", MIME, "appProperties", pending.properties()));
        var body = HttpRequest.BodyPublishers.concat(
                HttpRequest.BodyPublishers.ofString("--" + boundary + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n"
                        + metadata + "\r\n--" + boundary + "\r\nContent-Type: " + MIME + "\r\n\r\n"),
                HttpRequest.BodyPublishers.ofFile(snapshot),
                HttpRequest.BodyPublishers.ofString("\r\n--" + boundary + "--\r\n"));
        var request = HttpRequest.newBuilder(URI.create(
                        "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&supportsAllDrives=true"))
                .timeout(Duration.ofMinutes(3)).header("Authorization", "Bearer " + token)
                .header("Content-Type", "multipart/related; boundary=" + boundary).POST(body).build();
        int status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
        if (status != 200 && status != 201 && status != 409) {
            throw httpFailure(status);
        }
    }

    private static IOException httpFailure(int status) {
        return new IOException("Drive’i pilvesaatmine jäi kinnitamata (HTTP " + status
                + "). Proovi uuesti. Sama saatmiskatse jätkub senise versiooni ID-ga.");
    }

    private static Path sibling(Path path, String suffix) {
        return path.resolveSibling(path.getFileName() + suffix);
    }

    private static void clearPending(Path journal, Path snapshot) throws IOException {
        Files.deleteIfExists(journal);
        Files.deleteIfExists(snapshot);
    }

    private static String checksum(Path file) throws IOException {
        try (var input = Files.newInputStream(file)) {
            var digest = MessageDigest.getInstance("SHA-256");
            input.transferTo(new java.security.DigestOutputStream(java.io.OutputStream.nullOutputStream(), digest));
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    record Pending(String fileId, String planId, String revisionId, String baseFileId,
                   String operationId, String sha256, long size, String name) {
        Map<String, String> properties() {
            return Map.of("pplan.kind", "revision", "pplan.contract", "1", "pplan.planId", planId,
                    "pplan.revisionId", revisionId, "pplan.baseFileId", baseFileId,
                    "pplan.operationId", operationId, "pplan.sha256", sha256,
                    "pplan.format", Integer.toString(PlanFileService.CURRENT_FORMAT_VERSION));
        }

        boolean matches(JsonNode response, String parent) {
            return fileId.equals(response.path("id").asText())
                    && !response.path("trashed").asBoolean(true)
                    && response.path("parents").size() == 1
                    && parent.equals(response.path("parents").path(0).asText())
                    && sha256.equals(response.path("sha256Checksum").asText())
                    && size == response.path("size").asLong(-1)
                    && properties().entrySet().stream().allMatch(entry ->
                            entry.getValue().equals(response.path("appProperties").path(entry.getKey()).asText()));
        }
    }
}
