package ee.matteus.plaanisepp.gui;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlaaniseppLauncherTest {
    @Test
    void startsPackagedApplicationDirectly() {
        assertEquals(List.of("Program Files/Plaanisepp.exe"),
                PlaaniseppLauncher.newWindowCommand("Program Files/Plaanisepp.exe", "jdk", "app", ""));
    }

    @Test
    void keepsJavaFxModulePathWhenLaunchingFromDevelopmentBuild() {
        assertEquals(List.of(Path.of("jdk", "bin", "java").toString(),
                        "--module-path", "JavaFX jars", "--add-modules", "javafx.controls,javafx.fxml,javafx.swing",
                        "--enable-native-access=javafx.graphics", "-cp", "app classes", PlaaniseppLauncher.class.getName()),
                PlaaniseppLauncher.newWindowCommand("", "jdk", "app classes", "JavaFX jars"));
    }

    @Test
    void canLaunchWithJavaFxOnClassPathOnly() {
        assertEquals(List.of(Path.of("jdk", "bin", "java").toString(), "-cp", "lib/*", PlaaniseppLauncher.class.getName()),
                PlaaniseppLauncher.newWindowCommand("", "jdk", "lib/*", ""));
    }
}
