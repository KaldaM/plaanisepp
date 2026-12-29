package ee.matteus.plaanisepp.gui;

import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.Optional;

final class SharedDriveCatalogDialog {
    private SharedDriveCatalogDialog() {
    }

    static boolean retryOpen(Window owner, String planName, String reason) {
        var alert = UiTheme.dialog(new Alert(Alert.AlertType.ERROR));
        alert.initOwner(owner);
        alert.setTitle("Tiimi pilveplaanid");
        alert.setHeaderText("Plaani avamine ebaõnnestus");
        var message = new Label("Plaan „" + planName + "“\n\n" + reason
                + "\n\n„Proovi uuesti“ avab sama plaaniversiooni.");
        message.setWrapText(true);
        message.setMinHeight(Region.USE_PREF_SIZE);
        alert.getDialogPane().setContent(message);
        alert.getDialogPane().setPrefWidth(490);
        alert.setResizable(true);
        var retry = new ButtonType("Proovi uuesti", ButtonBar.ButtonData.OK_DONE);
        alert.getButtonTypes().setAll(retry, ButtonType.CANCEL);
        return alert.showAndWait().orElse(ButtonType.CANCEL) == retry;
    }

    static Optional<Choice> show(Window owner, SharedDriveCatalog.Listing listing, String currentFolder,
                                 SharedDriveCatalog.PlanRef previousSelection) {
        var dialog = UiTheme.dialog(new Dialog<Choice>());
        dialog.initOwner(owner);
        dialog.setTitle("Tiimi pilveplaanid");
        var open = new ButtonType("Ava plaan", ButtonBar.ButtonData.OK_DONE);
        var register = new ButtonType("Lisa avatud plaan", ButtonBar.ButtonData.OTHER);
        var history = new ButtonType("Versiooniajalugu", ButtonBar.ButtonData.OTHER);
        var resolve = new ButtonType("Jäta haru aktiivseks", ButtonBar.ButtonData.OTHER);
        dialog.getDialogPane().getButtonTypes().setAll(open, history, register, ButtonType.CANCEL);
        if (listing.festivals().stream().anyMatch(festival ->
                festival.editor() && festival.plans().stream().anyMatch(SharedDriveCatalog.PlanRef::conflict))) {
            dialog.getDialogPane().getButtonTypes().add(2, resolve);
        }
        var resolveButton = dialog.getDialogPane().lookupButton(resolve);

        var root = new TreeItem<Row>();
        for (var festival : listing.festivals()) {
            String role = festival.editor() ? "toimetaja" : "vaataja";
            var group = new TreeItem<>(new Row(festival.name() + " · " + role, festival, null));
            group.setExpanded(true);
            for (var plan : festival.plans()) {
                String label = plan.name() + "\n" + plan.details().description();
                if (plan.conflict()) {
                    String id = plan.fileId();
                    label += " · Konflikti haru " + id.substring(Math.max(0, id.length() - 8));
                }
                group.getChildren().add(new TreeItem<>(new Row(label, festival, plan)));
            }
            root.getChildren().add(group);
        }
        var tree = new TreeView<>(root);
        tree.setShowRoot(false);
        tree.setPrefSize(560, 310);
        var help = new Label();
        help.setWrapText(true);
        var compare = new Button("Võrdle versioone…");
        compare.managedProperty().bind(compare.visibleProperty());
        compare.setMinWidth(Button.USE_PREF_SIZE);
        compare.setOnAction(event -> {
            Row selected = tree.getSelectionModel().getSelectedItem().getValue();
            dialog.setResult(new Choice(selected.festival(), selected.plan(), false, false, false, true));
        });
        HBox.setHgrow(help, Priority.ALWAYS);
        var content = new VBox(9, new HBox(10, help, compare), tree);
        if (listing.festivals().isEmpty()) {
            var subject = new TextField(listing.subject());
            subject.setEditable(false);
            content.getChildren().addAll(new Label("Sellel kontol pole veel festivale. Kontotunnus haldurile"), subject);
        }
        dialog.getDialogPane().setContent(content);
        sizeActionButtons(dialog);
        var selection = tree.getSelectionModel().selectedItemProperty();
        Runnable update = () -> {
            Row row = selection.get() == null ? null : selection.get().getValue();
            boolean planSelected = row != null && row.plan() != null;
            compare.setVisible(planSelected && row.plan().conflict());
            dialog.getDialogPane().lookupButton(open).setDisable(!planSelected);
            dialog.getDialogPane().lookupButton(history).setDisable(!planSelected);
            if (resolveButton != null) {
                resolveButton.setDisable(!planSelected || !row.plan().conflict() || !row.festival().editor());
            }
            boolean canRegister = row != null && row.plan() == null
                    && row.festival().editor() && row.festival().folderId().equals(currentFolder);
            dialog.getDialogPane().lookupButton(register).setDisable(!canRegister);
            help.setText(registrationHelp(row, currentFolder));
        };
        selection.addListener((obs, old, item) -> update.run());
        var previousRow = root.getChildren().stream().flatMap(group -> group.getChildren().stream())
                .filter(item -> previousSelection != null
                        && item.getValue().plan().fileId().equals(previousSelection.fileId()))
                .findFirst();
        previousRow.or(() -> root.getChildren().stream()
                        .filter(item -> item.getValue().festival().editor()
                                && item.getValue().festival().folderId().equals(currentFolder)).findFirst())
                .ifPresent(tree.getSelectionModel()::select);
        update.run();
        dialog.setResultConverter(button -> {
            if (selection.get() == null || button == ButtonType.CANCEL) return null;
            Row row = selection.get().getValue();
            return new Choice(row.festival(), row.plan(), button == register, button == history, button == resolve, false);
        });
        return dialog.showAndWait();
    }

    private static void sizeActionButtons(Dialog<?> dialog) {
        var pane = dialog.getDialogPane();
        pane.getButtonTypes().forEach(type -> ButtonBar.setButtonUniformSize(pane.lookupButton(type), false));
        pane.applyCss();
        for (var type : pane.getButtonTypes()) {
            var button = (Button) pane.lookupButton(type);
            // Leave room for JavaFX's pixel rounding at fractional display scales.
            button.setPrefWidth(button.prefWidth(-1) + 2);
            button.setMinWidth(Button.USE_PREF_SIZE);
        }
    }

    private static String registrationHelp(Row row, String currentFolder) {
        if (row != null && row.plan() != null && row.plan().conflict()) {
            return "Plaanil on mitu aktiivset versiooni. Võrdlus avaneb brauseris ja jätab harud alles.";
        }
        if (currentFolder.isEmpty()) {
            return "Avatud plaani lisamiseks vali kõigepealt „Saada pilve”. Kataloogist saad plaane juba avada.";
        }
        if (row == null || row.plan() != null) {
            return "Avatud plaani lisamiseks vali ülemise taseme festivali rida.";
        }
        if (!row.festival().editor()) {
            return "Sellesse festivali plaani lisamiseks on vaja toimetajaõigust.";
        }
        if (!row.festival().folderId().equals(currentFolder)) {
            return "Avatud plaan on saadetud teise festivali Drive’i kausta.";
        }
        return "Vajuta „Lisa avatud plaan”, et siduda selle Drive’i versioon festivaliga „"
                + row.festival().name() + "”.";
    }

    record Choice(SharedDriveCatalog.Festival festival, SharedDriveCatalog.PlanRef plan,
                  boolean register, boolean history, boolean resolve, boolean compare) {}

    private record Row(String label, SharedDriveCatalog.Festival festival, SharedDriveCatalog.PlanRef plan) {
        @Override public String toString() {
            return label;
        }
    }
}
