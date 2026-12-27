package ee.matteus.plaanisepp.gui;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.util.Optional;

final class PlanFileDialogs {
    private PlanFileDialogs() {
    }

    static Optional<File> choosePlanToOpen(Stage owner, File initialDirectory) {
        FileChooser fileChooser = createPlanFileChooser(initialDirectory);
        return Optional.ofNullable(fileChooser.showOpenDialog(owner));
    }

    static Optional<File> choosePlanToSave(Stage owner, File initialDirectory, File currentPlanFile) {
        FileChooser fileChooser = createPlanFileChooser(initialDirectory);
        if (currentPlanFile != null) {
            fileChooser.setInitialFileName(currentPlanFile.getName());
        }
        return Optional.ofNullable(fileChooser.showSaveDialog(owner))
                .map(PlanFileNames::ensurePlanExtension);
    }

    enum ConflictChoice { SAVE_COPY, RELOAD, CANCEL }

    static ConflictChoice localConflict(Stage owner, File file) {
        Alert alert = UiTheme.dialog(new Alert(Alert.AlertType.WARNING));
        alert.initOwner(owner);
        alert.setTitle("Kohalik salvestuskonflikt");
        alert.setHeaderText("Fail „" + file.getName() + "“ on muutunud või eemaldatud");
        alert.setContentText("Sinu muudatused on selles aknas alles. Salvesta need uue nimega või jätka "
                + "muutmist. Kettalt uuesti avades kaotad selle akna salvestamata muudatused.");
        var copy = new ButtonType("Salvesta koopia…");
        var reload = new ButtonType("Ava kettalt");
        alert.getButtonTypes().setAll(copy, reload, ButtonType.CANCEL);
        alert.getDialogPane().setPrefWidth(530);
        alert.getDialogPane().lookupButton(reload).setDisable(!file.isFile());
        var choice = alert.showAndWait().orElse(ButtonType.CANCEL);
        if (choice == copy) return ConflictChoice.SAVE_COPY;
        if (choice == reload) return ConflictChoice.RELOAD;
        return ConflictChoice.CANCEL;
    }

    static Optional<File> chooseCopy(Stage owner, File original) {
        var chooser = createPlanFileChooser(original.getAbsoluteFile().getParentFile());
        chooser.setTitle("Salvesta koopia uue nimega");
        chooser.setInitialFileName(original.getName().replaceFirst("(?i)\\.pplan$", "") + " – koopia.pplan");
        return Optional.ofNullable(chooser.showSaveDialog(owner)).map(PlanFileNames::ensurePlanExtension);
    }

    static UnsavedChangesChoice confirmUnsavedChanges(Stage owner) {
        Alert alert = UiTheme.dialog(new Alert(Alert.AlertType.CONFIRMATION));
        alert.initOwner(owner);
        alert.setTitle("Salvestamata muudatused");
        alert.setHeaderText("Plaanis on salvestamata muudatusi");
        alert.setContentText("Kas soovid enne jätkamist plaani salvestada?");
        ButtonType saveButton = new ButtonType("Salvesta");
        ButtonType discardButton = new ButtonType("Ära salvesta");
        alert.getButtonTypes().setAll(saveButton, discardButton, ButtonType.CANCEL);

        ButtonType choice = alert.showAndWait().orElse(ButtonType.CANCEL);
        if (choice == saveButton) {
            return UnsavedChangesChoice.SAVE;
        }
        if (choice == discardButton) {
            return UnsavedChangesChoice.DISCARD;
        }
        return UnsavedChangesChoice.CANCEL;
    }

    private static FileChooser createPlanFileChooser(File initialDirectory) {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Plaanisepa plaan");
        if (initialDirectory != null && initialDirectory.isDirectory()) {
            fileChooser.setInitialDirectory(initialDirectory);
        }
        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Plaanifail", "*.pplan"));
        return fileChooser;
    }

    enum UnsavedChangesChoice {
        SAVE,
        DISCARD,
        CANCEL
    }
}
