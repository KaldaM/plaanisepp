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
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

final class GoogleDrivePlanUpload {
    private static final String MIME = "application/vnd.plaanisepp.pplan";
    private static final String FILE_FIELDS =
            "supportsAllDrives=true&fields=id,parents,size,sha256Checksum,appProperties,trashed,modifiedTime,lastModifyingUser(displayName)";
    private final ObjectMapper json = new ObjectMapper();
    private final GoogleDrivePlanImport drive;

    GoogleDrivePlanUpload(GoogleDrivePlanImport drive) {
        this.drive = drive;
    }

    enum Outcome { SENT, ALREADY_CURRENT, OLDER_SNAPSHOT_SENT }

    record TeamDestination(SharedDriveCatalog.Festival festival, String account) {
        void check(String folderId) throws IOException {
            if (!festival.editor() || !festival.folderId().equals(folderId)) {
                throw new IOException("Plaan ei kuulu valitud festivali kausta või sul puudub toimetajaõigus.");
            }
        }
    }

    Outcome upload(Path file, String expectedHash, String planName, Path configuration,
                   Consumer<URI> openBrowser, String catalogAddress) throws IOException, InterruptedException {
        return upload(file, expectedHash, planName, configuration, openBrowser, catalogAddress, null);
    }

    Outcome upload(Path file, String expectedHash, String planName, Path configuration,
                   Consumer<URI> openBrowser, String catalogAddress, TeamDestination team)
            throws IOException, InterruptedException {
        Path lockPath = sibling(file, ".upload.lock");
        try (var channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var lock = channel.tryLock()) {
            if (lock == null) {
                throw new IOException("Seda töökoopiat saadetakse juba pilve.");
            }
            return uploadLocked(file, expectedHash, planName, configuration, openBrowser, catalogAddress, team);
        } catch (OverlappingFileLockException exception) {
            throw new IOException("Seda töökoopiat saadetakse juba pilve.");
        }
    }

    private Outcome uploadLocked(Path file, String expectedHash, String planName, Path configuration,
                                 Consumer<URI> openBrowser, String catalogAddress, TeamDestination team)
            throws IOException, InterruptedException {
        PlanFileSession.checkVersion(file, expectedHash);
        var repository = LocalPlanWorkingCopyRepository.openDefault();
        var copy = repository.findWorkingCopy(file).orElseThrow(() -> new IOException("Avatud plaani töökoopiat ei leitud."));
        CloudPlanRevision source = copy.cloudRevision();
        Path journal = sibling(file, ".upload.json");
        Path snapshot = sibling(file, ".upload.pplan");
        Pending pending = Files.exists(journal) ? json.readValue(journal.toFile(), Pending.class) : null;
        if (pending != null && source != null && source.fileId().equals(pending.fileId())) {
            clearPending(journal, snapshot);
            pending = null;
        }
        if (team != null) {
            if (source != null) team.check(source.festivalFolderId());
            if (pending != null) {
                team.check(pending.folderId());
                if (!team.account().equals(pending.account())) {
                    throw new IOException("Jätka pooleli saatmist sama Google’i kontoga.");
                }
            }
        }
        if (pending == null && source != null && expectedHash.equals(source.sourceSha256())) {
            return Outcome.ALREADY_CURRENT;
        }
        String baseFileId = source == null ? "" : source.fileId();
        if (pending != null && (!pending.baseFileId().equals(baseFileId)
                || !LocalPlanWorkingCopyRepository.sha256(snapshot).equals(pending.sha256()) || Files.size(snapshot) != pending.size())) {
            throw new IOException("Pooleli jäänud pilvesaatmise andmed ei klapi töökoopia alusversiooniga.");
        }

        CloudPlanRevision destination = source;
        if (pending != null) {
            // A retry must use the account that reserved the Drive file ID.
            destination = source == null ? pending.firstUploadDestination() : pending.resumeDestination(source);
        } else if (source != null && copy.catalogOutbox().isEmpty()) {
            destination = drive.uploadDestination(configuration, openBrowser, source, catalogAddress);
        }
        GoogleDrivePlanImport.Authorization access;
        String parent;
        JsonNode folder;
        if (destination == null && team == null) {
            access = drive.chooseFestivalFolder(configuration, openBrowser);
            parent = access.selectedId();
            folder = readFestivalFolder(parent, access.token());
        } else {
            parent = destination == null ? team.festival().folderId() : destination.festivalFolderId();
            access = destination == null
                    ? drive.festivalAccess(configuration, openBrowser, parent, team.account(), false)
                    : drive.authorizeKnownPlan(configuration, openBrowser, destination);
            folder = null;
            try {
                folder = readFestivalFolder(parent, access.token());
            } catch (GoogleDrivePlanImport.DriveRequestException exception) {
                if (exception.status() != 403 && exception.status() != 404) {
                    throw exception;
                }
            }
            if (folder == null || !folder.path("isAppAuthorized").asBoolean()) {
                access = destination == null
                        ? drive.festivalAccess(configuration, openBrowser, parent, team.account(), true)
                        : drive.authorize(configuration, openBrowser, destination);
                folder = readFestivalFolder(parent, access.token());
            }
        }
        if (team != null && !team.account().equals(access.account())) {
            throw new IOException("Vali sama Google’i konto, millega avasid tiimi plaanid.");
        }
        if (!folder.path("isAppAuthorized").asBoolean()
                || !folder.path("mimeType").asText().equals("application/vnd.google-apps.folder")
                || folder.path("trashed").asBoolean()
                || !folder.path("capabilities").path("canAddChildren").asBoolean()) {
            throw new IOException("Selle kontoga ei saa festivalikausta faile lisada.");
        }
        if (pending == null) {
            if (source != null) {
                verifyBase(destination, access.token(), catalogAddress, configuration, openBrowser);
            }
            pending = stage(file, expectedHash, planName, journal, snapshot, source, access, parent);
        }
        DriveRevisionDetails details;
        try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()) {
            var stored = getRevision(client, pending.fileId(), access.token());
            if (stored.statusCode() == 404) {
                createRevision(client, pending, snapshot, parent, access.token());
                stored = getRevision(client, pending.fileId(), access.token());
            }
            if (stored.statusCode() != 200) {
                throw httpFailure(stored.statusCode());
            }
            JsonNode confirmed = json.readTree(stored.body());
            if (!pending.matches(confirmed, parent)) {
                throw new IOException("Drive’i versiooni kontroll ebaõnnestus. Kohalik töö säilis.");
            }
            details = DriveRevisionDetails.fromDrive(confirmed);
        }
        repository.confirmUpload(copy, new CloudPlanRevision(access.clientId(), access.account(),
                source == null ? parent : source.rootFolderId(), parent, pending.fileId(), pending.planId(), pending.revisionId(),
                pending.baseFileId(), pending.sha256(), Instant.now()), catalogAddress, details);
        clearPending(journal, snapshot);
        return pending.sha256().equals(LocalPlanWorkingCopyRepository.sha256(file)) ? Outcome.SENT : Outcome.OLDER_SNAPSHOT_SENT;
    }

    private JsonNode readFestivalFolder(String parent, String token) throws IOException, InterruptedException {
        if (!parent.matches("[A-Za-z0-9_-]+")) {
            throw new IOException("Registris olev festivalikausta ID ei ole korrektne.");
        }
        return drive.readJson(drive.get("files/" + parent
                + "?supportsAllDrives=true&fields=mimeType,trashed,isAppAuthorized,capabilities(canAddChildren)", token));
    }

    private void verifyBase(CloudPlanRevision source, String token, String catalogAddress, Path configuration,
                            Consumer<URI> openBrowser) throws IOException, InterruptedException {
        try {
            JsonNode base = drive.readJson(drive.get("files/" + source.fileId() + "?" + FILE_FIELDS, token));
            if (base.path("trashed").asBoolean() || !base.path("parents").path(0).asText().equals(source.festivalFolderId())
                    || !base.path("sha256Checksum").asText().equals(source.sourceSha256())) {
                throw new IOException("Drive’i alusfail on muutunud või teisaldatud. Ava selle praegune versioon eraldi.");
            }
        } catch (GoogleDrivePlanImport.DriveRequestException failure) {
            if (catalogAddress.isBlank() || (failure.status() != 403 && failure.status() != 404)) throw failure;
            var catalog = new SharedDriveCatalog(catalogAddress);
            String identity = drive.signInToCatalog(configuration, openBrowser, source);
            catalog.readRevision(identity, source, true);
        }
    }

    private Pending stage(Path file, String expectedHash, String name, Path journal, Path snapshot, CloudPlanRevision source,
                          GoogleDrivePlanImport.Authorization access, String parent)
            throws IOException, InterruptedException {
        String token = access.token();
        String fileId = drive.readJson(drive.get("files/generateIds?count=1&space=drive", token))
                .path("ids").path(0).asText();
        if (!fileId.matches("[A-Za-z0-9_-]+")) {
            throw new IOException("Drive ei tagastanud uue versiooni ID-d.");
        }
        Files.copy(file, snapshot, StandardCopyOption.REPLACE_EXISTING);
        try {
            PlanFileSession.checkVersion(snapshot, expectedHash);
        } catch (IOException failure) {
            Files.deleteIfExists(snapshot);
            throw failure;
        }
        String revisionId = UUID.randomUUID().toString();
        String planId = source == null ? UUID.randomUUID().toString() : source.catalogPlanId();
        String label = name.replaceAll("[\\p{Cntrl}/\\\\]", " ").strip();
        if (label.isBlank()) {
            label = "Plaan";
        }
        Pending pending = new Pending(fileId, planId, revisionId, source == null ? "" : source.fileId(),
                UUID.randomUUID().toString(), expectedHash, Files.size(snapshot),
                label + " — " + revisionId + ".pplan", access.clientId(), access.account(), parent);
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

    record Pending(String fileId, String planId, String revisionId, String baseFileId,
                   String operationId, String sha256, long size, String name,
                   String clientId, String account, String folderId) {
        CloudPlanRevision resumeDestination(CloudPlanRevision source) throws IOException {
            if (!source.connectionId().equals(clientId) || !source.festivalFolderId().equals(folderId)
                    || account == null || account.isBlank()) {
                throw new IOException("Pooleli oleva pilvesaatmise konto või festivalikaust ei klapi.");
            }
            return source.forAccount(account);
        }

        CloudPlanRevision firstUploadDestination() throws IOException {
            if (clientId == null || account == null || folderId == null) {
                throw new IOException("Pooleli oleva esimese pilvesaatmise sihtkoht puudub.");
            }
            return new CloudPlanRevision(clientId, account, folderId, folderId, fileId, planId, revisionId,
                    "", sha256, Instant.EPOCH);
        }

        Map<String, String> properties() {
            var properties = new java.util.HashMap<>(Map.of("pplan.kind", "revision", "pplan.contract", "1",
                    "pplan.planId", planId, "pplan.revisionId", revisionId, "pplan.operationId", operationId,
                    "pplan.sha256", sha256, "pplan.format", Integer.toString(PlanFileService.CURRENT_FORMAT_VERSION)));
            if (!baseFileId.isEmpty()) {
                properties.put("pplan.baseFileId", baseFileId);
            }
            return properties;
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
