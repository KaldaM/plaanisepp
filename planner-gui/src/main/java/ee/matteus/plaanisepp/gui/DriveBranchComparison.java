package ee.matteus.plaanisepp.gui;

import ee.matteus.plaanisepp.core.model.EventPlan;
import ee.matteus.plaanisepp.core.service.PlanFileService;
import ee.matteus.plaanisepp.core.service.WebViewExporter;
import ee.matteus.plaanisepp.core.service.WebViewMapper;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

final class DriveBranchComparison {
    private DriveBranchComparison() {}

    record Pair(SharedDriveCatalog.PlanRef left, SharedDriveCatalog.PlanRef right) {}

    static Optional<Pair> choose(Window owner, List<SharedDriveCatalog.PlanRef> branches) {
        if (branches.size() < 2) return Optional.empty();
        if (branches.size() == 2) return Optional.of(new Pair(branches.getFirst(), branches.getLast()));
        var dialog = UiTheme.dialog(new Dialog<Pair>());
        dialog.initOwner(owner);
        dialog.setTitle("Võrdle versioone");
        dialog.setHeaderText("Vali kaks aktiivset versiooni");
        var left = selector(branches, 0);
        var right = selector(branches, 1);
        dialog.getDialogPane().setContent(new VBox(8, new Label("Vasakul"), left, new Label("Paremal"), right));
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dialog.getDialogPane().lookupButton(ButtonType.OK).disableProperty()
                .bind(left.valueProperty().isEqualTo(right.valueProperty()));
        dialog.setResultConverter(button -> button == ButtonType.OK
                ? new Pair(left.getValue().plan(), right.getValue().plan()) : null);
        return dialog.showAndWait();
    }

    static Optional<SharedDriveCatalog.PlanRef> chooseOther(Window owner, List<SharedDriveCatalog.PlanRef> others) {
        if (others.isEmpty()) return Optional.empty();
        if (others.size() == 1) return Optional.of(others.getFirst());
        var dialog = UiTheme.dialog(new Dialog<SharedDriveCatalog.PlanRef>());
        dialog.initOwner(owner);
        dialog.setTitle("Ava haru uues aknas");
        dialog.setHeaderText("Vali aktiivne haru");
        var selected = selector(others, 0);
        dialog.getDialogPane().setContent(selected);
        var open = new ButtonType("Ava uues aknas", javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(open, ButtonType.CANCEL);
        dialog.setResultConverter(button -> button == open ? selected.getValue().plan() : null);
        return dialog.showAndWait();
    }

    static String branchLabel(String id) {
        return id.substring(Math.max(0, id.length() - 8));
    }

    private record Option(SharedDriveCatalog.PlanRef plan) {
        @Override public String toString() {
            String id = plan.fileId();
            return plan.details().description() + " · " + branchLabel(id);
        }
    }

    private static ComboBox<Option> selector(List<SharedDriveCatalog.PlanRef> branches, int selected) {
        var box = new ComboBox<Option>();
        branches.forEach(ref -> box.getItems().add(new Option(ref)));
        box.getSelectionModel().select(selected);
        box.setMaxWidth(Double.MAX_VALUE);
        return box;
    }

    // Only the two confirmed cloud snapshots are rendered. Never load a local path supplied by a plan.
    static Path prepare(Pair pair, GoogleDrivePlanImport drive, Path configuration, SharedDriveCatalog catalog,
                        java.util.function.Consumer<java.net.URI> openBrowser) throws IOException, InterruptedException {
        var left = load(drive.readCatalogPlan(configuration, openBrowser, catalog, pair.left()).bytes());
        var right = load(drive.readCatalogPlan(configuration, openBrowser, catalog, pair.right()).bytes());
        return write(pair, left, right);
    }

    static EventPlan load(byte[] bytes) throws IOException {
        if (bytes.length == 0) throw new IOException("Võrdluseks saadud plaanifail on tühi.");
        Path file = Files.createTempFile("plaanisepp-compare-", ".pplan");
        try {
            Files.write(file, bytes);
            return new PlanFileService().load(file);
        } finally {
            Files.deleteIfExists(file);
        }
    }

    static Path write(Pair pair, EventPlan left, EventPlan right) throws IOException {
        Path directory = Files.createTempDirectory("plaanisepp-compare-");
        directory.toFile().deleteOnExit();
        String a = panel(directory, "A", pair.left(), left, right);
        String b = panel(directory, "B", pair.right(), right, left);
        Path index = directory.resolve("index.html");
        index.toFile().deleteOnExit();
        return Files.writeString(index, """
                <!doctype html><html lang="et"><meta charset="utf-8">
                <title>Võrdle versioone · Plaanisepp</title>
                <style>
                body{margin:0;display:grid;grid-template-columns:1fr 1fr;height:100dvh;
                     color:#20354b;background:#dae2eb;gap:2px;font:14px system-ui}
                section{display:flex;flex-direction:column;min-width:0;background:white}
                header{padding:10px 14px;overflow-wrap:anywhere;line-height:1.55;max-height:22vh;overflow:auto}
                small{color:#53677b} iframe{flex:1;width:100%;border:0}
                </style>
                """ + a + b + "</html>");
    }

    private static String panel(Path directory, String side, SharedDriveCatalog.PlanRef ref,
                                EventPlan plan, EventPlan other) throws IOException {
        byte[] image = plan.packagedMapImage();
        int width = 0, height = 0;
        if (image.length > 0) {
            var map = ImageIO.read(new ByteArrayInputStream(image));
            if (map == null) throw new IOException("Versiooni aluskaarti ei saanud lugeda.");
            width = map.getWidth();
            height = map.getHeight();
        }
        var view = new WebViewExporter().prepare(plan, WebViewMapper.Profile.TECHNICIAN, image, width, height);
        Path file = directory.resolve(side + ".html");
        file.toFile().deleteOnExit();
        Files.writeString(file, view.html());
        var otherIds = other.objects().stream().map(object -> object.id()).collect(Collectors.toSet());
        var unique = plan.objects().stream().filter(object -> !otherIds.contains(object.id()))
                .map(object -> object.name().isBlank() ? "Nimetu objekt" : object.name()).toList();
        String summary = unique.isEmpty() ? "Ainult siin olevaid objekte pole."
                : "Ainult siin: " + unique.stream().limit(6).collect(Collectors.joining(", "))
                + (unique.size() > 6 ? " ja veel " + (unique.size() - 6) : "");
        return "<section><header><strong>" + side + " · " + escape(ref.name()) + "</strong><br><small>"
                + escape(new Option(ref).toString()) + "</small><br>" + escape(summary)
                + "</header><iframe sandbox=\"allow-scripts\" title=\"Versioon " + side
                + "\" src=\"" + side + ".html\"></iframe></section>";
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
