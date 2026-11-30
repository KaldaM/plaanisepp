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
import java.nio.file.*;
import java.util.function.Consumer;
import java.util.zip.ZipFile;

final class WebViewExportDialog {
    private WebViewExportDialog() {}
    static void export(Stage owner, EventPlan plan, boolean organizer, Image map, Consumer<String> openBrowser) {
        ChoiceDialog<String> choice = profileDialog(owner, organizer);
        var selected = choice.showAndWait();
        if (selected.isEmpty()) return;
        try {
            byte[] png = encodeMap(plan, map);
            Path preview = Files.createTempDirectory("plaanisepp-preview-");
            preview.toFile().deleteOnExit();
            Path archive = preview.resolve("view.zip"), html = preview.resolve("index.html");
            archive.toFile().deleteOnExit(); html.toFile().deleteOnExit();
            new WebViewExporter().exportZip(plan, switch (selected.get()) { case "Loataotluse vaade" -> Profile.PERMIT; case "Korraldajavaade" -> Profile.ORGANIZER; default -> Profile.TECHNICIAN; },
                    png, map == null ? 0 : (int) map.getWidth(), map == null ? 0 : (int) map.getHeight(), archive);
            try (var zip = new ZipFile(archive.toFile())) {
                Files.copy(zip.getInputStream(zip.getEntry("index.html")), html);
            }
            openBrowser.accept(html.toUri().toString());
            Alert review = new Alert(Alert.AlertType.CONFIRMATION);
            review.initOwner(owner); UiTheme.dialog(review);
            review.setTitle("Veebiekspordi eelvaade");
            review.setHeaderText("Eelvaade avati brauseris");
            Label reviewText = new Label("Kontrolli jagatava plaani sisu brauseris. ZIP sisaldab sama plaani. Brauseris tehtud peitmisvalikud ei muuda ekspordipaketti. Kui soovid sisu muuta, katkesta ning muuda plaani või ekspordiprofiili.");
            reviewText.setWrapText(true); reviewText.setPrefWidth(460);
            reviewText.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
            review.getDialogPane().setContent(reviewText);
            review.getDialogPane().setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
            review.setResizable(true);
            ButtonType save = new ButtonType("Salvesta ZIP…", ButtonBar.ButtonData.OK_DONE);
            review.getButtonTypes().setAll(save, ButtonType.CANCEL);
            if (review.showAndWait().orElse(ButtonType.CANCEL) != save) return;
            FileChooser chooser = new FileChooser(); chooser.setTitle("Ekspordi veebivaade");
            chooser.setInitialFileName(defaultFileName(plan.name()));
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Veebipakett (ZIP)", "*.zip"));
            File file = chooser.showSaveDialog(owner); if (file == null) return;
            Files.copy(archive, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            completionDialog(owner).showAndWait();
        } catch (IOException | RuntimeException ex) {
            Alert error = new Alert(Alert.AlertType.ERROR, ex.getMessage()); error.initOwner(owner);
            UiTheme.dialog(error); error.setTitle("Veebieksport ebaõnnestus"); error.showAndWait();
        }
    }

    static byte[] encodeMap(EventPlan plan, Image map) throws IOException {
        if (!plan.mapImagePath().isBlank() && (map == null || map.isError())) {
            throw new IOException("Plaani aluskaarti ei õnnestunud lugeda. Taasta kaart enne eksporti.");
        }
        var png = new ByteArrayOutputStream();
        if (map != null && !ImageIO.write(SwingFXUtils.fromFXImage(map, null), "png", png)) {
            throw new IOException("Kaardi PNG-kodeerimine ebaõnnestus.");
        }
        return png.toByteArray();
    }

    static ChoiceDialog<String> profileDialog(Stage owner, boolean organizer) {
        ChoiceDialog<String> choice = new ChoiceDialog<>(organizer ? "Korraldajavaade" : "Tehnikavaade",
                "Korraldajavaade", "Tehnikavaade", "Loataotluse vaade");
        choice.initOwner(owner); UiTheme.dialog(choice);
        choice.setTitle("Ekspordi veebivaade");
        choice.setHeaderText("Vali jagatava paketi sisu");
        Label description = new Label("Korraldajavaade jätab elektri- ja kaabliandmed välja.\nLoataotluse vaates on ainult nähtavad kaardiobjektid: inventar, märkmed, tekstikastid, grupinimed ja tehniline info jäävad välja. Objektinimed ja aluskaart säilivad.");
        description.setWrapText(true); description.setPrefWidth(480);
        description.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        var content = choice.getDialogPane().getContent();
        var layout = new javafx.scene.layout.VBox(12, description, content);
        choice.getDialogPane().setContent(layout);
        choice.getDialogPane().setPrefWidth(540);
        choice.getDialogPane().setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        choice.setResizable(true);
        return choice;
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
