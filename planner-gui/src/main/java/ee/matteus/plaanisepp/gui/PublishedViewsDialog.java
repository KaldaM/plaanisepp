package ee.matteus.plaanisepp.gui;

import ee.matteus.plaanisepp.gui.SharedDriveCatalog.Publication;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

final class PublishedViewsDialog {
    private PublishedViewsDialog() {}

    record Choice(Publication view, boolean update) {}

    private static void setMessage(Alert alert, String text, double width) {
        var message = new Label(text);
        message.setWrapText(true);
        message.setMinHeight(Region.USE_PREF_SIZE);
        alert.getDialogPane().setContent(message);
        alert.getDialogPane().setPrefWidth(width);
        alert.setResizable(true);
    }

    static boolean showConflict(Window owner) {
        var alert = UiTheme.dialog(new Alert(Alert.AlertType.WARNING));
        alert.initOwner(owner);
        alert.setTitle("Veebivaate uuendamine");
        alert.setHeaderText("Veebivaade muutus vahepeal");
        setMessage(alert, "Pärast loendi avamist uuendati veebivaadet või suleti link. "
                + "Sinu muudatusi ei avaldatud. Need on selles aknas alles.\n\n"
                + "Ava värske loend ja kontrolli viimast versiooni enne uut avaldamist.", 490);
        var refresh = new ButtonType("Ava värske loend", ButtonBar.ButtonData.OK_DONE);
        var back = new ButtonType("Tagasi plaani", ButtonBar.ButtonData.CANCEL_CLOSE);
        alert.getButtonTypes().setAll(refresh, back);
        return alert.showAndWait().orElse(back) == refresh;
    }

    static Optional<Choice> show(Window owner, SharedDriveCatalog catalog, List<Publication> views,
                                      Consumer<URI> openBrowser) {
        var dialog = UiTheme.dialog(new Dialog<Choice>());
        dialog.initOwner(owner);
        dialog.setTitle("Avaldatud veebivaated");
        dialog.setHeaderText("Festivalid, kus oled toimetaja");
        dialog.setResizable(true);

        var filter = new TextField();
        filter.setPromptText("Otsi festivali või plaani nime järgi");
        var rows = new ListView<Publication>();
        rows.setPrefSize(650, 310);
        rows.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(Publication view, boolean empty) {
                super.updateItem(view, empty);
                setText(empty || view == null ? null : description(view));
            }
        });
        rows.setPlaceholder(new Label(views.isEmpty() ? "Avaldatud veebivaateid pole." : "Otsingule vastavaid vaateid pole."));
        var filtered = FXCollections.observableArrayList(views).filtered(view -> true);
        rows.setItems(filtered);
        filter.textProperty().addListener((obs, previous, value) -> {
            String query = value.strip().toLowerCase(Locale.ROOT);
            rows.getSelectionModel().clearSelection();
            filtered.setPredicate(view -> view.festivalName().toLowerCase(Locale.ROOT).contains(query)
                    || view.planName().toLowerCase(Locale.ROOT).contains(query));
        });

        var link = new TextField();
        link.setEditable(false);
        link.setPromptText("Vali loendist aktiivne veebivaade");
        var open = new Button("Ava brauseris");
        var copy = new Button("Kopeeri link");
        var replace = new ButtonType("Uuenda linki…", ButtonBar.ButtonData.OTHER);
        var revoke = new ButtonType("Sulge link…", ButtonBar.ButtonData.OTHER);
        var pane = dialog.getDialogPane();
        pane.getButtonTypes().setAll(replace, revoke, ButtonType.CLOSE);
        var updateLink = pane.lookupButton(replace);
        var closeLink = pane.lookupButton(revoke);
        HBox.setHgrow(link, Priority.ALWAYS);
        VBox.setVgrow(rows, Priority.ALWAYS);
        pane.setContent(new VBox(10, filter, rows, new HBox(8, link, open, copy)));
        var selection = rows.getSelectionModel();
        Runnable update = () -> {
            Publication view = selection.getSelectedItem();
            boolean active = view != null && view.active();
            open.setDisable(!active);
            copy.setDisable(!active);
            closeLink.setDisable(!active);
            updateLink.setDisable(view == null || !view.canUpdate());
            copy.setText("Kopeeri link");
            link.setText(active ? catalog.shareLink(view).toString() : "");
        };
        selection.selectedItemProperty().addListener((obs, old, selected) -> update.run());
        update.run();
        open.setOnAction(event -> openBrowser.accept(catalog.shareLink(selection.getSelectedItem())));
        copy.setOnAction(event -> {
            var content = new ClipboardContent();
            content.putString(link.getText());
            if (Clipboard.getSystemClipboard().setContent(content)) copy.setText("Kopeeritud");
            else link.selectAll();
        });
        closeLink.addEventFilter(ActionEvent.ACTION, event -> {
            var view = selection.getSelectedItem();
            var confirm = UiTheme.dialog(new Alert(Alert.AlertType.CONFIRMATION));
            confirm.initOwner(pane.getScene().getWindow());
            confirm.setTitle("Sulge jagamislink");
            confirm.setHeaderText(description(view));
            setMessage(confirm, "Selle lingi kaudu ei saa plaani enam avada. Juba avatud leht ja alla laaditud "
                    + "koopiad jäävad alles. Uue lingi saamiseks tuleb plaan uuesti avaldada.", 510);
            var accept = new ButtonType("Sulge link");
            confirm.getButtonTypes().setAll(accept, ButtonType.CANCEL);
            if (confirm.showAndWait().orElse(ButtonType.CANCEL) != accept) event.consume();
        });
        dialog.setResultConverter(button -> button == revoke || button == replace
                ? new Choice(selection.getSelectedItem(), button == replace) : null);
        return dialog.showAndWait();
    }

    static String description(Publication view) {
        String status = view.active() ? "Aktiivne" : "Suletud " + DriveRevisionDetails.displayTime(view.revokedAt());
        String author = view.publishedBy().isBlank() ? "Avaldaja teadmata" : view.publishedBy().replaceAll("\\R", " ");
        String title = view.planName().isBlank() ? "Nimetu plaan" : view.planName().replaceAll("\\R", " ");
        String suffix = view.id().substring(Math.max(0, view.id().length() - 8));
        String details = "Avaldatud " + DriveRevisionDetails.displayTime(view.publishedAt()) + " · " + author;
        if (!view.updatedAt().isBlank()) {
            String editor = view.updatedBy().isBlank() ? "Muutja teadmata" : view.updatedBy().replaceAll("\\R", " ");
            details += "\nUuendatud " + DriveRevisionDetails.displayTime(view.updatedAt()) + " · " + editor;
        }
        return title + " · " + view.festivalName() + " · " + suffix + " · " + status + "\n" + details;
    }
}
