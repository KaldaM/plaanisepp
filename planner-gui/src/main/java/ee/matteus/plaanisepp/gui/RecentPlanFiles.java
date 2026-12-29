package ee.matteus.plaanisepp.gui;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.Map;
import java.util.HashMap;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.prefs.Preferences;

final class RecentPlanFiles {
    private static final String PREFERENCE_PREFIX = "recentPlanFile.";
    private static final int MAX_FILES = 10;

    private final Preferences preferences;

    RecentPlanFiles(Preferences preferences) {
        this.preferences = preferences;
    }

    List<Path> load() {
        List<Path> existingFiles = new ArrayList<>();
        for (int index = 0; index < MAX_FILES; index++) {
            String value = preferences.get(PREFERENCE_PREFIX + index, "");
            if (value.isBlank()) {
                continue;
            }
            try {
                Path path = Path.of(value).toAbsolutePath().normalize();
                if (Files.isRegularFile(path) && !existingFiles.contains(path)) {
                    existingFiles.add(path);
                }
            } catch (InvalidPathException ignored) {
                // Vigane või teise operatsioonisüsteemi tee eemaldatakse loendist.
            }
        }
        List<Path> recent = distinctPlans(existingFiles);
        store(recent);
        return recent;
    }

    void remember(File file) {
        if (file == null) {
            return;
        }
        Path path = file.toPath().toAbsolutePath().normalize();
        LinkedHashSet<Path> orderedFiles = new LinkedHashSet<>();
        orderedFiles.add(path);
        orderedFiles.addAll(load());
        store(distinctPlans(List.copyOf(orderedFiles)).stream().limit(MAX_FILES).toList());
    }

    private static List<Path> distinctPlans(List<Path> files) {
        if (files.stream().noneMatch(LocalPlanWorkingCopyRepository::isWorkingCopyPath)) return List.copyOf(files);
        try {
            return distinctPlans(files, LocalPlanWorkingCopyRepository.openDefault().workingCopies());
        } catch (IOException failure) {
            return List.copyOf(files);
        }
    }

    static List<Path> distinctPlans(List<Path> files, List<LocalPlanWorkingCopyRepository.WorkingCopy> copies) {
        Map<Path, CloudPlanRevision> revisions = new HashMap<>();
        for (var copy : copies) {
            if (copy.cloudRevision() != null) revisions.put(copy.localFile(), copy.cloudRevision());
        }
        record CloudKey(String folder, String plan) {}
        var seen = new HashSet<CloudKey>();
        return files.stream().filter(file -> {
            var revision = revisions.get(file);
            return revision == null || seen.add(new CloudKey(revision.festivalFolderId(), revision.catalogPlanId()));
        }).toList();
    }

    void remove(Path path) {
        if (path == null) {
            return;
        }
        Path normalizedPath = path.toAbsolutePath().normalize();
        store(load().stream().filter(file -> !file.equals(normalizedPath)).toList());
    }

    private void store(List<Path> files) {
        for (int index = 0; index < MAX_FILES; index++) {
            if (index < files.size()) {
                preferences.put(PREFERENCE_PREFIX + index, files.get(index).toString());
            } else {
                preferences.remove(PREFERENCE_PREFIX + index);
            }
        }
    }
}
