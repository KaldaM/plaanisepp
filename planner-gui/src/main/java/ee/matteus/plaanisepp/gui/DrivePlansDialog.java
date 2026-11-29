package ee.matteus.plaanisepp.gui;

import ee.matteus.plaanisepp.core.service.PlanFileService;
import javafx.beans.binding.Bindings;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.io.IOException;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Comparator;
import java.util.Optional;
import java.util.TreeMap;

final class DrivePlansDialog {
    private DrivePlansDialog() {
    }

    static Optional<Choice> show(Window owner, List<LocalPlanWorkingCopyRepository.WorkingCopy> copies) {
        var dialog = UiTheme.dialog(new Dialog<Choice>());
        dialog.initOwner(owner);
        dialog.setTitle("Pilveplaanid");
        dialog.setHeaderText("Selles arvutis ühendatud plaanid");
        var root = new TreeItem<Row>();
        var groups = new TreeMap<String, TreeItem<Row>>(String.CASE_INSENSITIVE_ORDER);
        var files = new PlanFileService();
        var time = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withZone(ZoneId.systemDefault());

        copies.stream().filter(copy -> copy.cloudRevision() != null)
                .sorted(Comparator.comparing(
                        (LocalPlanWorkingCopyRepository.WorkingCopy copy) ->
                                copy.cloudRevision().lastConfirmedExchangeAt()).reversed())
                .forEach(copy -> {
                    PlanFileService.PlanMetadata metadata = readMetadata(files, copy);
                    String festival = metadata.festivalName().isBlank() ? "Festival määramata" : metadata.festivalName();
                    var group = groups.computeIfAbsent(festival, name -> new TreeItem<>(new Row(name, null)));
                    String label = metadata.planName() + "  ·  " + time.format(copy.cloudRevision().lastConfirmedExchangeAt());
                    group.getChildren().add(new TreeItem<>(new Row(label, copy)));
                });
        root.getChildren().setAll(groups.values());
        groups.values().forEach(group -> group.setExpanded(true));
        TreeView<Row> tree = new TreeView<>(root);
        tree.setShowRoot(false);
        tree.setPrefSize(550, 320);
        Label instructions = new Label(groups.isEmpty()
                ? "Ühenda esimene plaan menüüst „Ava Google Drive’ist…”."
                : "Ava kohalik töökoopia või laadi Google’ist selle teadaolev versioon.");
        instructions.setWrapText(true);
        dialog.getDialogPane().setContent(new VBox(10, instructions, tree));
        ButtonType local = new ButtonType("Ava töökoopia", ButtonBar.ButtonData.OK_DONE);
        ButtonType cloud = new ButtonType("Ava Drive’i versioon", ButtonBar.ButtonData.OTHER);
        dialog.getDialogPane().getButtonTypes().addAll(local, cloud, ButtonType.CANCEL);
        var selected = tree.getSelectionModel().selectedItemProperty();
        var folderOrEmpty = Bindings.createBooleanBinding(() ->
                selected.get() == null || selected.get().getValue().copy() == null, selected);
        dialog.getDialogPane().lookupButton(local).disableProperty().bind(folderOrEmpty);
        dialog.getDialogPane().lookupButton(cloud).disableProperty().bind(folderOrEmpty);
        dialog.setResultConverter(button -> button == ButtonType.CANCEL || folderOrEmpty.get() ? null
                : new Choice(selected.get().getValue().copy(), button == cloud));
        if (!groups.isEmpty()) {
            tree.getSelectionModel().select(groups.firstEntry().getValue().getChildren().getFirst());
        }
        return dialog.showAndWait();
    }

    private static PlanFileService.PlanMetadata readMetadata(PlanFileService service,
                                                            LocalPlanWorkingCopyRepository.WorkingCopy copy) {
        try {
            return service.readMetadata(copy.localFile());
        } catch (IOException | RuntimeException exception) {
            return new PlanFileService.PlanMetadata("Kohalik töökoopia pole loetav", "");
        }
    }

    record Choice(LocalPlanWorkingCopyRepository.WorkingCopy copy, boolean fromDrive) {
    }

    private record Row(String label, LocalPlanWorkingCopyRepository.WorkingCopy copy) {
        @Override
        public String toString() {
            return label;
        }
    }
}
