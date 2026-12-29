package ee.matteus.plaanisepp.gui;

import ee.matteus.plaanisepp.core.model.EventPlan;
import ee.matteus.plaanisepp.core.service.PlanFileService;

import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import static ee.matteus.plaanisepp.gui.LocalPlanWorkingCopyRepository.sha256;

final class PlanFileSession {
    static final class FileConflict extends IOException {
        FileConflict() {
            super("Plaanifail on pärast avamist muutunud või eemaldatud. Sinu muudatused on selles aknas alles.");
        }
    }

    // The plan itself is replaced on save. Lock a stable file across processes instead.
    private static final Object SAVE_MUTEX = new Object();
    private final PlanFileService planFileService = new PlanFileService();
    private File currentFile;
    private String currentHash;
    private File lastUsedDirectory;

    EventPlan load(File file) throws IOException {
        Path path = file.toPath();
        String before = sha256(path);
        EventPlan loadedPlan = planFileService.load(path);
        if (!before.equals(sha256(path))) {
            throw new IOException("Plaan muutus avamise ajal. Ava see uuesti.");
        }
        track(file, before);
        return loadedPlan;
    }

    PlanFileService.PlanMetadata readMetadata(Path file) throws IOException {
        return planFileService.readMetadata(file);
    }

    EventPlan loadWithoutMapAssets(Path file) throws IOException {
        return planFileService.loadWithoutMapAssets(file);
    }

    void save(EventPlan plan, File file) throws IOException {
        save(plan, file, false);
    }

    void saveCopy(EventPlan plan, File file) throws IOException {
        save(plan, file, true);
    }

    private void save(EventPlan plan, File file, boolean newCopy) throws IOException {
        Path target = file.toPath().toAbsolutePath().normalize();
        Path directory = Path.of(System.getProperty("user.home"), ".plaanisepp");
        Files.createDirectories(directory);
        synchronized (SAVE_MUTEX) {
            try (var channel = FileChannel.open(directory.resolve("plan-save.lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                 var lock = channel.lock()) {
                if (newCopy && !Files.notExists(target)) {
                    throw new IOException("Vali koopiale uus failinimi. Selle nimega fail on juba olemas.");
                }
                if (isCurrentFile(target)) checkVersion(target, currentHash);
                planFileService.save(plan, target);
                useSavedFile(file);
            }
        }
    }

    private boolean isCurrentFile(Path target) throws IOException {
        if (currentFile == null) return false;
        Path current = currentFile.toPath().toAbsolutePath().normalize();
        return target.equals(current) || (Files.exists(current) && Files.exists(target)
                && Files.isSameFile(current, target));
    }

    static void checkVersion(Path file, String expected) throws IOException {
        try {
            if (!sha256(file).equals(expected)) throw new FileConflict();
        } catch (NoSuchFileException missing) {
            throw new FileConflict();
        }
    }

    void useSavedFile(File file) throws IOException {
        track(file, sha256(file.toPath()));
    }

    private void track(File file, String hash) {
        currentHash = hash;
        currentFile = file;
        rememberDirectory(file);
    }

    String currentHash() {
        return currentHash;
    }

    File currentFile() {
        return currentFile;
    }

    void clearCurrentFile() {
        currentFile = null;
        currentHash = null;
    }

    File initialDirectory() {
        if (lastUsedDirectory != null && lastUsedDirectory.isDirectory()) {
            return lastUsedDirectory;
        }
        if (currentFile != null && !LocalPlanWorkingCopyRepository.isWorkingCopyPath(currentFile.toPath())
                && currentFile.getParentFile() != null
                && currentFile.getParentFile().isDirectory()) {
            return currentFile.getParentFile();
        }
        return null;
    }

    void rememberDirectory(File file) {
        if (file != null && !LocalPlanWorkingCopyRepository.isWorkingCopyPath(file.toPath())
                && file.getParentFile() != null && file.getParentFile().isDirectory()) {
            lastUsedDirectory = file.getParentFile();
        }
    }
}
