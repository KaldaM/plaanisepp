package ee.matteus.plaanisepp.gui;

import ee.matteus.plaanisepp.core.model.EventPlan;
import ee.matteus.plaanisepp.core.service.WebViewExporter;
import ee.matteus.plaanisepp.core.service.WebViewMapper.Profile;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javax.imageio.ImageIO;
import java.io.*;

final class WebViewExportDialog {
    private WebViewExportDialog() {}
    static void export(Stage owner, EventPlan plan, boolean organizer, Image map) {
        ChoiceDialog<String> choice = new ChoiceDialog<>(organizer ? "Korraldajavaade" : "Tehnikavaade",
                "Korraldajavaade", "Tehnikavaade", "Loataotluse vaade");
        choice.initOwner(owner); UiTheme.dialog(choice);
        choice.setTitle("Ekspordi veebivaade");
        choice.setHeaderText("Vali jagatava paketi sisu");
        Label description = new Label("Korraldajavaade jätab elektri- ja kaabliandmed välja.\nLoataotluse vaates on ainult nähtavad kaardiobjektid: inventar, märkmed, tekstikastid, grupinimed ja tehniline info jäävad välja. Objektinimed ja aluskaart säilivad.");
        description.setWrapText(true); description.setPrefWidth(460);
        choice.getDialogPane().setExpandableContent(description);
        choice.getDialogPane().setExpanded(true);
        var selected = choice.showAndWait();
        if (selected.isEmpty()) return;
        FileChooser chooser = new FileChooser(); chooser.setTitle("Ekspordi veebivaade");
        chooser.setInitialFileName(defaultFileName(plan.name()));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Veebipakett (ZIP)", "*.zip"));
        File file = chooser.showSaveDialog(owner); if (file == null) return;
        try {
            if (!plan.mapImagePath().isBlank() && (map == null || map.isError()))
                throw new IOException("Plaani aluskaarti ei õnnestunud lugeda. Taasta kaart enne eksporti.");
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            if (map != null && !ImageIO.write(SwingFXUtils.fromFXImage(map, null), "png", png))
                throw new IOException("Kaardi PNG-kodeerimine ebaõnnestus.");
            new WebViewExporter().exportZip(plan, switch (selected.get()) { case "Loataotluse vaade" -> Profile.PERMIT; case "Korraldajavaade" -> Profile.ORGANIZER; default -> Profile.TECHNICIAN; },
                    png.toByteArray(), map == null ? 0 : (int) map.getWidth(), map == null ? 0 : (int) map.getHeight(), file.toPath());
            completionDialog(owner).showAndWait();
        } catch (IOException | RuntimeException ex) {
            Alert error = new Alert(Alert.AlertType.ERROR, ex.getMessage()); error.initOwner(owner);
            UiTheme.dialog(error); error.setTitle("Veebieksport ebaõnnestus"); error.showAndWait();
        }
    }

    static Alert completionDialog(Stage owner) {
        Alert done = new Alert(Alert.AlertType.INFORMATION);
        done.initOwner(owner); UiTheme.dialog(done); done.setTitle("Veebivaade eksporditud");
        done.setHeaderText("Veebipakett on valmis");
        Label instructions = new Label("Paki ZIP lahti ja ava index.html brauseris.\n\nVõid jagada ka ainult index.html faili: see sisaldab kaarti ja andmeid.\n\nTelefoni failieelvaade ei pruugi JavaScripti käivitada. Ava fail veebibrauseris või avalda pakett staatilisel veebimajutusel.");
        instructions.setWrapText(true);
        instructions.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        instructions.setPrefWidth(460);
        done.getDialogPane().setContent(instructions);
        done.getDialogPane().setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        done.setResizable(true);
        return done;
    }

    static String defaultFileName(String planName) {
        String name = planName == null ? "" : planName.strip().replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").replaceAll("\\s+", "_");
        return "veebivaade-" + (name.isBlank() ? "Nimetu_plaan" : name) + ".zip";
    }
}
