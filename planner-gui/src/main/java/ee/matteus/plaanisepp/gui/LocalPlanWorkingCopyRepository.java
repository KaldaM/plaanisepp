package ee.matteus.plaanisepp.gui;

import ee.matteus.plaanisepp.core.model.EventPlan;
import ee.matteus.plaanisepp.core.service.PlanFileService;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;

/**
 * Persistent, provider-independent storage for local plan working copies.
 *
 * <p>The registry is deliberately sidecar metadata: neither tokens nor cloud
 * identifiers are put into a {@code .pplan} file or an undo snapshot.</p>
 */
final class LocalPlanWorkingCopyRepository {
    private static final String REGISTRY_FILE = "working-copies.properties";
    private static final String COPIES_DIRECTORY = "plans";
    private static final String REGISTRY_VERSION = "1";

    // A second channel in the same JVM would throw OverlappingFileLockException instead of waiting.
    private static final Object REGISTRY_MUTEX = new Object();

    private final Path directory;
    private final Path copiesDirectory;
    private final Path registryFile;
    private final PlanFileService planFileService;
    private volatile List<WorkingCopy> workingCopies;

    LocalPlanWorkingCopyRepository(Path directory) throws IOException {
        this(directory, new PlanFileService());
    }

    LocalPlanWorkingCopyRepository(Path directory, PlanFileService planFileService) throws IOException {
        this.directory = directory.toAbsolutePath().normalize();
        this.copiesDirectory = this.directory.resolve(COPIES_DIRECTORY);
        this.registryFile = this.directory.resolve(REGISTRY_FILE);
        this.planFileService = planFileService;
        Files.createDirectories(copiesDirectory);
        this.workingCopies = readRegistry();
    }

    static Path defaultDirectory() {
        return Path.of(System.getProperty("user.home"), ".plaanisepp", "working-copies");
    }

    static boolean isWorkingCopyPath(Path file) {
        return file.toAbsolutePath().normalize().startsWith(defaultDirectory().resolve(COPIES_DIRECTORY));
    }

    static LocalPlanWorkingCopyRepository openDefault() throws IOException {
        return new LocalPlanWorkingCopyRepository(defaultDirectory());
    }

    List<WorkingCopy> workingCopies() {
        return List.copyOf(workingCopies);
    }

    Optional<WorkingCopy> findWorkingCopy(Path file) {
        Path normalized = file.toAbsolutePath().normalize();
        return workingCopies.stream().filter(copy -> copy.localFile().equals(normalized)).findFirst();
    }

    WorkingCopy createLocalPlan(EventPlan plan) throws IOException {
        UUID id = UUID.randomUUID();
        Path localFile = localFile(id);
        planFileService.save(plan, localFile);
        WorkingCopy workingCopy = new WorkingCopy(id, localFile, null, false);
        register(workingCopy);
        return workingCopy;
    }

    WorkingCopy importWorkingCopy(CloudPlanAdapter adapter, CloudPlanRevision revision) throws IOException {
        UUID id = UUID.randomUUID();
        Path temporaryFile = Files.createTempFile(copiesDirectory, ".pplan-import-", ".tmp");
        boolean imported = false;
        try (InputStream input = adapter.download(revision)) {
            Files.copy(input, temporaryFile, StandardCopyOption.REPLACE_EXISTING);
            String actualHash = sha256(temporaryFile);
            if (!actualHash.equals(revision.sourceSha256())) {
                throw new IOException("Allalaaditud plaani räsi ei vasta kinnitatud lähteräsi väärtusele.");
            }

            boolean requiresBaseMap = requiresBaseMap(temporaryFile);
            Path localFile = localFile(id);
            move(temporaryFile, localFile);
            WorkingCopy workingCopy = new WorkingCopy(id, localFile, revision, requiresBaseMap);
            register(workingCopy);
            imported = true;
            return workingCopy;
        } finally {
            if (!imported) {
                Files.deleteIfExists(temporaryFile);
            }
        }
    }

    private void register(WorkingCopy workingCopy) throws IOException {
        try {
            commitChange(null, workingCopy);
        } catch (IOException exception) {
            // Keep the saved plan recoverable even when the registry cannot be committed.
            throw new IOException("Töökoopia registrit ei saanud salvestada. Plaan säilis failis: "
                    + workingCopy.localFile(), exception);
        }
    }

    EventPlan open(WorkingCopy workingCopy) throws IOException {
        requireKnown(workingCopy);
        if (workingCopy.requiresBaseMap()) {
            throw new MissingBaseMapException(workingCopy.localFile());
        }
        return planFileService.load(workingCopy.localFile());
    }

    EventPlan openWithoutBaseMap(WorkingCopy workingCopy) throws IOException {
        requireKnown(workingCopy);
        return planFileService.loadWithoutMapAssets(workingCopy.localFile());
    }

    WorkingCopy save(WorkingCopy workingCopy, EventPlan plan) throws IOException {
        requireKnown(workingCopy);
        planFileService.save(plan, workingCopy.localFile());
        if (workingCopy.requiresBaseMap()) {
            WorkingCopy updated = workingCopy.withRequiresBaseMap(false);
            commitChange(workingCopy, updated);
            return updated;
        }
        return workingCopy;
    }

    String confirmedPlanName(WorkingCopy copy) throws IOException {
        requireKnown(copy);
        if (copy.cloudRevision() == null || !copy.cloudRevision().sourceSha256().equals(sha256(copy.localFile()))) {
            throw new IOException("Töökoopial on pilve saatmata muudatusi. Vali esmalt „Saada pilve”.");
        }
        return planFileService.readMetadata(copy.localFile()).planName();
    }

    void confirmUpload(WorkingCopy copy, CloudPlanRevision revision, String catalogAddress, DriveRevisionDetails details) throws IOException {
        var pending = new ArrayList<>(copy.catalogOutbox());
        if (!catalogAddress.isBlank() && !revision.baseFileId().isBlank()) {
            pending.add(new CatalogUpdate(catalogAddress, revision.planId(), revision.festivalFolderId(),
                    revision.fileId(), revision.baseFileId(), revision.sourceSha256(), details));
        }
        commitChange(copy, new WorkingCopy(copy.id(), copy.localFile(), revision, false, List.copyOf(pending)));
    }

    WorkingCopy acknowledgeCatalogUpdate(WorkingCopy copy, CatalogUpdate update) throws IOException {
        if (copy.catalogOutbox().isEmpty() || !copy.catalogOutbox().getFirst().equals(update)) {
            throw new IOException("Kataloogi ootel versioonide järjekord muutus.");
        }
        var updated = new WorkingCopy(copy.id(), copy.localFile(), copy.cloudRevision(), copy.requiresBaseMap(),
                List.copyOf(copy.catalogOutbox().subList(1, copy.catalogOutbox().size())));
        commitChange(copy, updated);
        return updated;
    }

    private void commitChange(WorkingCopy expected, WorkingCopy replacement) throws IOException {
        // Lock a stable sidecar: replacing the registry atomically changes the file being locked.
        synchronized (REGISTRY_MUTEX) {
            try (var channel = FileChannel.open(directory.resolve("working-copies.lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                 var lock = channel.lock()) {
                var latest = readRegistry();
                if (expected == null) {
                    if (latest.stream().anyMatch(copy -> copy.id().equals(replacement.id())
                            || copy.localFile().equals(replacement.localFile()))) {
                        throw new IOException("Töökoopia on juba registris.");
                    }
                    latest.add(replacement);
                } else {
                    int index = latest.indexOf(expected);
                    if (index < 0) {
                        throw new IOException("Selle töökoopia versioon või ootel uuendused muutusid teises aknas. "
                                + "Ava töökoopia uuesti ja kontrolli selle seisu.");
                    }
                    latest.set(index, replacement);
                }
                writeRegistry(latest);
                workingCopies = latest;
            }
        }
    }

    private boolean requiresBaseMap(Path file) throws IOException {
        EventPlan plan;
        try {
            plan = planFileService.load(file);
        } catch (IOException exception) {
            plan = planFileService.loadWithoutMapAssets(file);
        }
        String mapImagePath = plan.mapImagePath();
        return !plan.hasDownloadedBaseMaps()
                && !plan.hasPackagedMapImage()
                && mapImagePath != null
                && !mapImagePath.isBlank()
                && !mapImagePath.startsWith("classpath:");
    }

    private List<WorkingCopy> readRegistry() throws IOException {
        if (!Files.exists(registryFile)) {
            return new ArrayList<>();
        }
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(registryFile)) {
            properties.load(input);
        }
        if (!REGISTRY_VERSION.equals(properties.getProperty("version"))) {
            throw new IOException("Töökoopiate registri versioon ei ole toetatud.");
        }
        int count;
        try {
            count = Integer.parseInt(properties.getProperty("copy.count", ""));
        } catch (NumberFormatException exception) {
            throw new IOException("Töökoopiate registri kirjete arv ei ole korrektne.", exception);
        }
        if (count < 0) {
            throw new IOException("Töökoopiate registri kirjete arv ei ole korrektne.");
        }
        List<WorkingCopy> result = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            String prefix = "copy." + index + ".";
            UUID id = UUID.fromString(required(properties, prefix + "id"));
            Path localFile = resolveLocalFile(required(properties, prefix + "file"));
            boolean requiresBaseMap = Boolean.parseBoolean(properties.getProperty(prefix + "requiresBaseMap", "false"));
            CloudPlanRevision revision = Boolean.parseBoolean(properties.getProperty(prefix + "cloud", "false"))
                    ? new CloudPlanRevision(
                            required(properties, prefix + "connectionId"),
                            required(properties, prefix + "accountSub"),
                            required(properties, prefix + "rootFolderId"),
                            required(properties, prefix + "festivalFolderId"),
                            required(properties, prefix + "fileId"),
                            required(properties, prefix + "planId"),
                            required(properties, prefix + "revisionId"),
                            properties.getProperty(prefix + "baseFileId", ""),
                            required(properties, prefix + "sourceSha256"),
                            Instant.parse(required(properties, prefix + "lastConfirmedExchangeAt"))
                    )
                    : null;
            List<CatalogUpdate> outbox = new ArrayList<>();
            int queued = Integer.parseInt(properties.getProperty(prefix + "catalog.count", "0"));
            for (int item = 0; item < queued; item++) {
                String key = prefix + "catalog." + item + ".";
                outbox.add(new CatalogUpdate(required(properties, key + "address"), required(properties, key + "plan"),
                        required(properties, key + "folder"), required(properties, key + "file"),
                        required(properties, key + "base"), required(properties, key + "sha256"),
                        new DriveRevisionDetails(properties.getProperty(key + "modifiedAt", ""),
                                properties.getProperty(key + "modifiedBy", ""))));
            }
            result.add(new WorkingCopy(id, localFile, revision, requiresBaseMap, List.copyOf(outbox)));
        }
        result.sort(Comparator.comparing(WorkingCopy::id));
        return result;
    }

    private void writeRegistry(List<WorkingCopy> workingCopies) throws IOException {
        Properties properties = new Properties();
        properties.setProperty("version", REGISTRY_VERSION);
        properties.setProperty("copy.count", Integer.toString(workingCopies.size()));
        for (int index = 0; index < workingCopies.size(); index++) {
            WorkingCopy copy = workingCopies.get(index);
            String prefix = "copy." + index + ".";
            properties.setProperty(prefix + "id", copy.id().toString());
            properties.setProperty(prefix + "file", directory.relativize(copy.localFile()).toString());
            properties.setProperty(prefix + "requiresBaseMap", Boolean.toString(copy.requiresBaseMap()));
            if (!copy.catalogOutbox().isEmpty()) {
                properties.setProperty(prefix + "catalog.count", Integer.toString(copy.catalogOutbox().size()));
                for (int item = 0; item < copy.catalogOutbox().size(); item++) {
                    CatalogUpdate update = copy.catalogOutbox().get(item);
                    String key = prefix + "catalog." + item + ".";
                    properties.setProperty(key + "address", update.address());
                    properties.setProperty(key + "plan", update.planId());
                    properties.setProperty(key + "folder", update.folderId());
                    properties.setProperty(key + "file", update.fileId());
                    properties.setProperty(key + "base", update.baseFileId());
                    properties.setProperty(key + "sha256", update.sha256());
                    properties.setProperty(key + "modifiedAt", update.details().modifiedAt());
                    properties.setProperty(key + "modifiedBy", update.details().modifiedBy());
                }
            }
            if (copy.cloudRevision() != null) {
                CloudPlanRevision revision = copy.cloudRevision();
                properties.setProperty(prefix + "cloud", "true");
                properties.setProperty(prefix + "connectionId", revision.connectionId());
                properties.setProperty(prefix + "accountSub", revision.accountSub());
                properties.setProperty(prefix + "rootFolderId", revision.rootFolderId());
                properties.setProperty(prefix + "festivalFolderId", revision.festivalFolderId());
                properties.setProperty(prefix + "fileId", revision.fileId());
                properties.setProperty(prefix + "planId", revision.planId());
                properties.setProperty(prefix + "revisionId", revision.revisionId());
                properties.setProperty(prefix + "baseFileId", revision.baseFileId());
                properties.setProperty(prefix + "sourceSha256", revision.sourceSha256());
                properties.setProperty(prefix + "lastConfirmedExchangeAt", revision.lastConfirmedExchangeAt().toString());
            }
        }
        Path temporaryFile = Files.createTempFile(directory, ".working-copies-", ".tmp");
        boolean written = false;
        try {
            try (OutputStream output = Files.newOutputStream(temporaryFile)) {
                properties.store(output, "Plaanisepp local working copy registry");
            }
            move(temporaryFile, registryFile);
            written = true;
        } finally {
            if (!written) {
                Files.deleteIfExists(temporaryFile);
            }
        }
    }

    private Path localFile(UUID id) {
        return copiesDirectory.resolve(id + ".pplan");
    }

    private Path resolveLocalFile(String relativeFile) throws IOException {
        Path resolved = directory.resolve(relativeFile).normalize();
        if (!resolved.startsWith(directory)) {
            throw new IOException("Töökoopia failitee ei asu registri kaustas.");
        }
        return resolved;
    }

    private void requireKnown(WorkingCopy workingCopy) {
        if (!workingCopies.contains(workingCopy)) {
            throw new IllegalArgumentException("Töökoopia ei kuulu sellesse registrisse.");
        }
    }

    private static String required(Properties properties, String key) throws IOException {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IOException("Töökoopiate registrist puudub " + key + ".");
        }
        return value;
    }

    static String sha256(Path file) throws IOException {
        try (InputStream input = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            input.transferTo(new java.security.DigestOutputStream(OutputStream.nullOutputStream(), digest));
            return java.util.HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 puudub Java keskkonnast.", exception);
        }
    }

    private static void move(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    record CatalogUpdate(String address, String planId, String folderId, String fileId, String baseFileId,
                         String sha256, DriveRevisionDetails details) {}

    record WorkingCopy(UUID id, Path localFile, CloudPlanRevision cloudRevision, boolean requiresBaseMap,
                       List<CatalogUpdate> catalogOutbox) {
        WorkingCopy(UUID id, Path localFile, CloudPlanRevision cloudRevision, boolean requiresBaseMap) {
            this(id, localFile, cloudRevision, requiresBaseMap, List.of());
        }

        private WorkingCopy withRequiresBaseMap(boolean value) {
            return new WorkingCopy(id, localFile, cloudRevision, value, catalogOutbox);
        }
    }

    static final class MissingBaseMapException extends IOException {
        MissingBaseMapException(Path file) {
            super("Töökoopial puudub kaasatud aluskaart. Vali enne avamist kaardipilt: " + file);
        }
    }
}
