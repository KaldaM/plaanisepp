package ee.matteus.plaanisepp.gui;

import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.Optional;

final class SharedDriveCatalogDialog {
    private SharedDriveCatalogDialog() {
    }

    static Optional<Choice> show(Window owner, SharedDriveCatalog.Listing listing, String currentFolder) {
        var dialog = UiTheme.dialog(new Dialog<Choice>());
        dialog.initOwner(owner);
        dialog.setTitle("Tiimi pilveplaanid");
        var open = new ButtonType("Ava plaan", ButtonBar.ButtonData.OK_DONE);
        var register = new ButtonType("Lisa avatud plaan", ButtonBar.ButtonData.OTHER);
        dialog.getDialogPane().getButtonTypes().setAll(open, register, ButtonType.CANCEL);

        var root = new TreeItem<Row>();
        for (var festival : listing.festivals()) {
            String role = festival.editor() ? "toimetaja" : "vaataja";
            var group = new TreeItem<>(new Row(festival.name() + " · " + role, festival, null));
            group.setExpanded(true);
            for (var plan : festival.plans()) {
                String label = plan.conflict() ? plan.name() + " — konflikt · " + plan.fileId() : plan.name();
                group.getChildren().add(new TreeItem<>(new Row(label, festival, plan)));
            }
            root.getChildren().add(group);
        }
        var tree = new TreeView<>(root);
        tree.setShowRoot(false);
        tree.setPrefSize(560, 310);
        var help = new Label();
        help.setWrapText(true);
        var content = new VBox(9, help, tree);
        if (listing.festivals().isEmpty()) {
            var subject = new TextField(listing.subject());
            subject.setEditable(false);
            content.getChildren().addAll(new Label("Sellel kontol pole veel festivale. Kontotunnus haldurile"), subject);
        }
        dialog.getDialogPane().setContent(content);
        var selection = tree.getSelectionModel().selectedItemProperty();
        Runnable update = () -> {
            Row row = selection.get() == null ? null : selection.get().getValue();
            dialog.getDialogPane().lookupButton(open).setDisable(row == null || row.plan() == null);
            boolean canRegister = row != null && row.plan() == null
                    && row.festival().editor() && row.festival().folderId().equals(currentFolder);
            dialog.getDialogPane().lookupButton(register).setDisable(!canRegister);
            help.setText(registrationHelp(row, currentFolder));
        };
        selection.addListener((obs, old, item) -> update.run());
        root.getChildren().stream()
                .filter(item -> item.getValue().festival().editor()
                        && item.getValue().festival().folderId().equals(currentFolder))
                .findFirst().ifPresent(tree.getSelectionModel()::select);
        update.run();
        dialog.setResultConverter(button -> {
            if (selection.get() == null || button == ButtonType.CANCEL) return null;
            Row row = selection.get().getValue();
            return new Choice(row.festival(), row.plan(), button == register);
        });
        return dialog.showAndWait();
    }

    private static String registrationHelp(Row row, String currentFolder) {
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

    record Choice(SharedDriveCatalog.Festival festival, SharedDriveCatalog.PlanRef plan, boolean register) {}

    private record Row(String label, SharedDriveCatalog.Festival festival, SharedDriveCatalog.PlanRef plan) {
        @Override public String toString() {
            return label;
        }
    }
}
