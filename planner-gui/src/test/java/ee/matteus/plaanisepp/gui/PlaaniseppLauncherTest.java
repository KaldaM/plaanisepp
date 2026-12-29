package ee.matteus.plaanisepp.gui;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlaaniseppLauncherTest {
    @Test
    void startsPackagedApplicationDirectly() {
        assertEquals(List.of("Program Files/Plaanisepp.exe"),
                PlaaniseppLauncher.newWindowCommand("Program Files/Plaanisepp.exe", "jdk", "app", "", null));
    }

    @Test
    void keepsJavaFxModulePathWhenLaunchingFromDevelopmentBuild() {
        assertEquals(List.of(Path.of("jdk", "bin", "java").toString(),
                        "--module-path", "JavaFX jars", "--add-modules", "javafx.controls,javafx.fxml,javafx.swing",
                        "--enable-native-access=javafx.graphics", "-cp", "app classes", PlaaniseppLauncher.class.getName()),
                PlaaniseppLauncher.newWindowCommand("", "jdk", "app classes", "JavaFX jars", null));
    }

    @Test
    void passesTheExactWorkingCopyToBothLaunchersAsOneArgument() {
        var file = Path.of("kaks haru", "teine plaan.pplan");
        for (String launcher : List.of("Plaanisepp.exe", "")) {
            var command = PlaaniseppLauncher.newWindowCommand(launcher, "jdk", "lib/*", "", file);
            assertEquals(file.toAbsolutePath().toString(), StartupPlanFileResolver.resolve(
                    command.subList(command.size() - 1, command.size())).orElseThrow().toString());
        }
    }

    @Test
    void canLaunchWithJavaFxOnClassPathOnly() {
        assertEquals(List.of(Path.of("jdk", "bin", "java").toString(), "-cp", "lib/*", PlaaniseppLauncher.class.getName()),
                PlaaniseppLauncher.newWindowCommand("", "jdk", "lib/*", "", null));
    }
}
