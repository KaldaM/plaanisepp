package ee.matteus.plaanisepp.gui;

import javafx.application.Application;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class PlaaniseppLauncher {
    private PlaaniseppLauncher() {
    }

    public static void main(String[] args) {
        Application.launch(PlaaniseppApp.class, args);
    }

    static Process openNewWindow(Path planFile) throws IOException {
        // A separate application keeps document history, account and unsaved changes independent.
        var command = newWindowCommand(System.getProperty("jpackage.app-path", ""),
                System.getProperty("java.home"), System.getProperty("java.class.path"),
                System.getProperty("jdk.module.path", ""), planFile);
        return new ProcessBuilder(command).inheritIO().start();
    }

    static List<String> newWindowCommand(String launcher, String javaHome, String classPath, String modulePath, Path planFile) {
        var command = launcher.isBlank() ? javaCommand(javaHome, classPath, modulePath)
                : new ArrayList<>(List.of(launcher));
        if (planFile != null) command.add(planFile.toAbsolutePath().normalize().toString());
        return command;
    }

    private static ArrayList<String> javaCommand(String javaHome, String classPath, String modulePath) {
        var command = new ArrayList<String>();
        command.add(Path.of(javaHome, "bin", "java").toString());
        // Development launches can load JavaFX exclusively from the module path.
        if (!modulePath.isBlank()) {
            command.addAll(List.of("--module-path", modulePath, "--add-modules",
                    "javafx.controls,javafx.fxml,javafx.swing", "--enable-native-access=javafx.graphics"));
        }
        command.addAll(List.of("-cp", classPath, PlaaniseppLauncher.class.getName()));
        return command;
    }
}
