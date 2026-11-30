package ee.matteus.plaanisepp.gui;

import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.List;
import java.util.Optional;

final class DriveRevisionHistoryDialog {
    private DriveRevisionHistoryDialog() {
    }

    static Optional<Choice> show(Window owner, String name,
                                                      List<SharedDriveCatalog.Revision> revisions) {
        var dialog = UiTheme.dialog(new Dialog<Choice>());
        dialog.initOwner(owner);
        dialog.setTitle("Versiooniajalugu");
        dialog.setHeaderText(name);

        var rows = new ListView<String>();
        for (var revision : revisions) {
            rows.getItems().add(label(revision));
        }
        rows.setPrefSize(610, 180);
        var explanation = new Label(revisions.stream().anyMatch(revision -> revision.reference().conflict())
                ? "Viimased viis salvestust. Konflikt püsib, kuni paralleelsed harud on teadlikult lahendatud."
                : "Viimased viis salvestust. Valitud versioon avaneb eraldi töökoopiana.");
        explanation.setWrapText(true);
        dialog.getDialogPane().setContent(new VBox(10, explanation, rows));
        var open = new ButtonType("Ava eraldi töökoopiana", ButtonBar.ButtonData.OK_DONE);
        var back = new ButtonType("Tagasi", ButtonBar.ButtonData.BACK_PREVIOUS);
        dialog.getDialogPane().getButtonTypes().setAll(back, open, ButtonType.CANCEL);
        dialog.getDialogPane().lookupButton(open).disableProperty()
                .bind(rows.getSelectionModel().selectedIndexProperty().lessThan(0));
        dialog.setResultConverter(button -> {
            if (button == back) {
                return new Choice(true, null);
            }
            int index = rows.getSelectionModel().getSelectedIndex();
            return button == open && index >= 0 ? new Choice(false, revisions.get(index).reference()) : null;
        });
        if (!revisions.isEmpty()) {
            rows.getSelectionModel().selectFirst();
        }
        return dialog.showAndWait();
    }

    private static String label(SharedDriveCatalog.Revision revision) {
        String status = revision.reference().conflict() ? "Konflikti haru"
                : revision.head() ? "Praegune versioon" : "Varasem versioon";
        var details = revision.reference().details();
        String metadata = details.description();
        if (DriveRevisionDetails.displayTime(details.modifiedAt()).isBlank()) {
            String recorded = DriveRevisionDetails.displayTime(revision.recordedAt());
            if (!recorded.isBlank()) metadata += " · Kataloogi lisatud " + recorded;
            if (!revision.recordedBy().isBlank()) metadata += " · Lisaja " + revision.recordedBy();
        }
        String id = revision.reference().fileId();
        return status + " · " + metadata + " · " + id.substring(Math.max(0, id.length() - 8));
    }
    record Choice(boolean back, SharedDriveCatalog.PlanRef reference) {}
}
