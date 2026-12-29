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

    static Optional<Choice> show(Window owner, SharedDriveCatalog.Listing listing, CloudPlanRevision source, String planName,
                                 SharedDriveCatalog.PlanRef previousSelection) {
        var dialog = UiTheme.dialog(new Dialog<Choice>());
        dialog.initOwner(owner);
        dialog.setTitle("Tiimi pilveplaanid");
        var open = new ButtonType("Ava plaan", ButtonBar.ButtonData.OK_DONE);
        var register = new ButtonType("Lisa avatud plaan", ButtonBar.ButtonData.OTHER);
        var history = new ButtonType("Versiooniajalugu", ButtonBar.ButtonData.OTHER);
        var resolve = new ButtonType("Jäta haru aktiivseks…", ButtonBar.ButtonData.OTHER);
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
                    label += " · Konflikti haru " + DriveBranchComparison.branchLabel(id);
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
        var newWindow = new Button("Ava uues aknas");
        newWindow.managedProperty().bind(newWindow.visibleProperty());
        newWindow.setMinWidth(Button.USE_PREF_SIZE);
        newWindow.setOnAction(event -> {
            Row selected = tree.getSelectionModel().getSelectedItem().getValue();
            dialog.setResult(new Choice(selected.festival(), selected.plan(), Action.OPEN_WINDOW));
        });
        var compare = new Button("Võrdle versioone");
        compare.managedProperty().bind(compare.visibleProperty());
        compare.setMinWidth(Button.USE_PREF_SIZE);
        compare.setOnAction(event -> {
            Row selected = tree.getSelectionModel().getSelectedItem().getValue();
            dialog.setResult(new Choice(selected.festival(), selected.plan(), Action.COMPARE));
        });
        HBox.setHgrow(help, Priority.ALWAYS);
        var content = new VBox(9, new HBox(10, help, newWindow, compare), tree);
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
            newWindow.setVisible(compare.isVisible());
            dialog.getDialogPane().lookupButton(open).setDisable(!planSelected);
            dialog.getDialogPane().lookupButton(history).setDisable(!planSelected);
            if (resolveButton != null) {
                resolveButton.setDisable(!planSelected || !row.plan().conflict() || !row.festival().editor());
            }
            boolean canRegister = row != null && row.plan() == null
                    && canRegister(row.festival(), source);
            dialog.getDialogPane().lookupButton(register).setDisable(!canRegister);
            help.setText(registrationHelp(row, source, planName));
        };
        selection.addListener((obs, old, item) -> update.run());
        var previousRow = root.getChildren().stream().flatMap(group -> group.getChildren().stream())
                .filter(item -> previousSelection != null
                        && item.getValue().plan().fileId().equals(previousSelection.fileId()))
                .findFirst();
        var destinations = root.getChildren().stream()
                .filter(item -> canRegister(item.getValue().festival(), source)).toList();
        if (previousRow.isPresent()) tree.getSelectionModel().select(previousRow.get());
        else if (destinations.size() == 1) tree.getSelectionModel().select(destinations.getFirst());
        update.run();
        dialog.setResultConverter(button -> {
            if (selection.get() == null || button == ButtonType.CANCEL) return null;
            Row row = selection.get().getValue();
            Action action = button == register ? Action.REGISTER : button == history ? Action.HISTORY
                    : button == resolve ? Action.RESOLVE : Action.OPEN;
            return new Choice(row.festival(), row.plan(), action);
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

    static boolean canRegister(SharedDriveCatalog.Festival festival, CloudPlanRevision source) {
        return festival.editor() && (source == null || (festival.folderId().equals(source.festivalFolderId())
                && festival.plans().stream().noneMatch(plan -> plan.planId().equals(source.catalogPlanId()))));
    }

    private static String registrationHelp(Row row, CloudPlanRevision source, String planName) {
        if (row != null && row.plan() != null && row.plan().conflict()) {
            return "Ava valitud haru eraldi aknas või võrdle versioone brauseris.";
        }
        if (row == null || row.plan() != null) {
            return "Avatud plaani lisamiseks vali festivali rida.";
        }
        if (!row.festival().editor()) {
            return "Sellesse festivali saab plaane lisada ainult toimetaja.";
        }
        if (source != null && !row.festival().folderId().equals(source.festivalFolderId())) {
            return "Avatud plaan on saadetud teise festivali Drive’i kausta.";
        }
        if (!canRegister(row.festival(), source)) {
            return "Plaan on juba festivalil olemas. Muudatuste saatmiseks vali „Saada pilve”.";
        }
        return "„Lisa avatud plaan” salvestab plaani „" + planName + "” festivali „"
                + row.festival().name() + "” Drive’i kausta ja lisab selle tiimi loendisse.";
    }

    enum Action { OPEN, OPEN_WINDOW, REGISTER, HISTORY, RESOLVE, COMPARE }

    record Choice(SharedDriveCatalog.Festival festival, SharedDriveCatalog.PlanRef plan, Action action) {}

    private record Row(String label, SharedDriveCatalog.Festival festival, SharedDriveCatalog.PlanRef plan) {
        @Override public String toString() {
            return label;
        }
    }
}
