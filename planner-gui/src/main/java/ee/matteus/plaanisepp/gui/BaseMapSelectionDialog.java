package ee.matteus.plaanisepp.gui;

import ee.matteus.plaanisepp.core.map.BaseMapBounds;
import ee.matteus.plaanisepp.core.map.BaseMapDownload;
import ee.matteus.plaanisepp.core.map.MaaAmetWmsClient;
import ee.matteus.plaanisepp.core.map.RegularMapStyle;
import javafx.animation.PauseTransition;
import javafx.concurrent.Task;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.stage.Window;
import javafx.util.Duration;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Optional;

final class BaseMapSelectionDialog {
    private static final int PREVIEW_WIDTH = 900;
    private static final int PREVIEW_HEIGHT = 600;
    private static final double PREVIEW_BUFFER_FACTOR = 2.0;
    private static final double INITIAL_CENTER_X = 659_266.421;
    private static final double INITIAL_CENTER_Y = 6_474_323.917;
    private static final double INITIAL_WIDTH_METRES = 1_000;

    private final MaaAmetWmsClient client = new MaaAmetWmsClient();
    private final ImageView preview = new ImageView();
    private final Label areaLabel = new Label();
    private final Label outputLabel = new Label();
    private final TextField pixelsPerMetreField = new TextField("6.45");
    private final CheckBox automaticResolution = new CheckBox("Automaatne (suurim lubatud)");
    private final ComboBox<RegularMapStyle> regularMapStyle = new ComboBox<>();
    private final ToggleButton regularPreviewButton = new ToggleButton("Tavakaart");
    private final ToggleButton orthophotoPreviewButton = new ToggleButton("Ortofoto");
    private final Label previewStatus = new Label();
    private Task<Image> previewTask;
    private Task<BaseMapDownload> downloadTask;
    private final PauseTransition previewLoadDebounce = new PauseTransition(Duration.millis(180));
    private double centerX = INITIAL_CENTER_X;
    private double centerY = INITIAL_CENTER_Y;
    private double widthMetres = INITIAL_WIDTH_METRES;
    private double dragStartX;
    private double dragStartY;
    private double dragCenterX;
    private double dragCenterY;
    private double dragStartTranslateX;
    private double dragStartTranslateY;

    static Optional<BaseMapDownload> show(Window owner) {
        return new BaseMapSelectionDialog().showDialog(owner);
    }

    static Optional<BaseMapDownload> show(Window owner, BaseMapBounds initialBounds) {
        BaseMapSelectionDialog dialog = new BaseMapSelectionDialog();
        if (initialBounds != null) {
            dialog.centerX = (initialBounds.minX() + initialBounds.maxX()) / 2;
            dialog.centerY = (initialBounds.minY() + initialBounds.maxY()) / 2;
            dialog.widthMetres = initialBounds.widthMetres();
        }
        return dialog.showDialog(owner);
    }

    private Optional<BaseMapDownload> showDialog(Window owner) {
        Dialog<BaseMapDownload> dialog = UiTheme.dialog(new Dialog<>());
        dialog.initOwner(owner);
        dialog.setTitle("Määra aluskaart päriskaardilt");
        String instructions = "Lohista ja suumi kaarti. Raami sees olev ala lisatakse plaani.";
        dialog.setHeaderText(instructions);
        ButtonType downloadType = new ButtonType("Laadi aluskaardid", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(downloadType, ButtonType.CANCEL);

        preview.setFitWidth(PREVIEW_WIDTH * PREVIEW_BUFFER_FACTOR);
        preview.setFitHeight(PREVIEW_HEIGHT * PREVIEW_BUFFER_FACTOR);
        preview.setPreserveRatio(false);
        preview.setCursor(Cursor.OPEN_HAND);
        Rectangle frame = new Rectangle(PREVIEW_WIDTH - 4, PREVIEW_HEIGHT - 4, Color.TRANSPARENT);
        frame.getStyleClass().add("map-selection-frame");
        frame.setStrokeWidth(3);
        frame.setMouseTransparent(true);
        Label hint = new Label("Valitud ala");
        hint.getStyleClass().add("map-selection-hint");
        StackPane map = new StackPane(preview, frame, hint, previewStatus);
        previewStatus.getStyleClass().add("map-selection-hint");
        previewStatus.setMouseTransparent(true);
        previewStatus.setWrapText(true);
        previewStatus.setMaxWidth(PREVIEW_WIDTH - 20);
        StackPane.setAlignment(previewStatus, Pos.BOTTOM_LEFT);
        StackPane.setMargin(previewStatus, new Insets(8));
        StackPane.setAlignment(hint, Pos.TOP_LEFT);
        StackPane.setMargin(hint, new Insets(8));
        map.setMinSize(PREVIEW_WIDTH, PREVIEW_HEIGHT);
        map.setPrefSize(PREVIEW_WIDTH, PREVIEW_HEIGHT);
        map.setMaxSize(PREVIEW_WIDTH, PREVIEW_HEIGHT);
        map.setClip(new Rectangle(PREVIEW_WIDTH, PREVIEW_HEIGHT));
        installNavigation(map);

        pixelsPerMetreField.setPrefColumnCount(7);
        pixelsPerMetreField.textProperty().addListener((observable, oldValue, newValue) -> refreshLabels());
        automaticResolution.setSelected(true);
        automaticResolution.setTooltip(new javafx.scene.control.Tooltip(
                "Valib valitud ala jaoks suurima eraldusvõime, mis mahub 8000 px ja 40 MP piiridesse"
        ));
        automaticResolution.setOnAction(event -> {
            pixelsPerMetreField.setDisable(automaticResolution.isSelected());
            if (automaticResolution.isSelected()) updateOptimalResolution();
            refreshLabels();
        });
        pixelsPerMetreField.setDisable(true);
        regularMapStyle.getItems().addAll(RegularMapStyle.values());
        regularMapStyle.setValue(RegularMapStyle.GRAYSCALE);
        regularMapStyle.setOnAction(event -> loadPreview());
        ToggleGroup previewType = new ToggleGroup();
        regularPreviewButton.setToggleGroup(previewType);
        orthophotoPreviewButton.setToggleGroup(previewType);
        regularPreviewButton.setSelected(true);
        regularPreviewButton.setOnAction(event -> {
            regularMapStyle.setDisable(false);
            loadPreview();
        });
        orthophotoPreviewButton.setOnAction(event -> {
            regularMapStyle.setDisable(true);
            loadPreview();
        });
        GridPane settings = new GridPane();
        settings.setHgap(10);
        settings.setVgap(6);
        settings.addRow(0, new Label("Eelvaade:"), new HBox(0, regularPreviewButton, orthophotoPreviewButton));
        settings.addRow(1, new Label("Tavakaardi stiil:"), regularMapStyle);
        settings.addRow(2, new Label("Eraldusvõime:"), pixelsPerMetreField,
                new Label("pikslit meetri kohta"), automaticResolution);
        settings.addRow(3, new Label("Valitud ala:"), areaLabel);
        settings.addRow(4, new Label("Väljund:"), outputLabel);
        Label attribution = new Label("Kaardiandmed: Maa- ja Ruumiamet. Alla laaditakse nii põhikaart kui ortofoto.");
        attribution.getStyleClass().add("muted");
        outputLabel.getStyleClass().add("feedback");
        BorderPane content = new BorderPane(map);
        content.setBottom(new javafx.scene.layout.VBox(8, settings, attribution));
        BorderPane.setMargin(content.getBottom(), new Insets(12, 0, 0, 0));
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().setPrefWidth(PREVIEW_WIDTH + 40);
        updateOptimalResolution();
        refreshLabels();
        loadPreview();

        var download = dialog.getDialogPane().lookupButton(downloadType);
        dialog.setResultConverter(button -> null);
        download.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            int[] dimensions;
            try {
                dimensions = outputDimensions();
            } catch (IllegalArgumentException failure) {
                showError("Aluskaartide allalaadimine ebaõnnestus", failure.getMessage());
                return;
            }
            cancelPreview();
            var area = bounds();
            var style = regularMapStyle.getValue();
            content.setDisable(true);
            download.setDisable(true);
            dialog.setHeaderText("Laadin põhikaarti ja ortofotot. Laadimise saad tühistada.");
            downloadTask = new Task<>() {
                @Override protected BaseMapDownload call() throws IOException, InterruptedException {
                    return client.download(area, dimensions[0], dimensions[1], style);
                }
            };
            downloadTask.setOnSucceeded(done -> dialog.setResult(downloadTask.getValue()));
            downloadTask.setOnFailed(done -> {
                content.setDisable(false);
                download.setDisable(false);
                dialog.setHeaderText(instructions);
                showError("Aluskaartide allalaadimine ebaõnnestus", downloadTask.getException().getMessage());
            });
            Thread.startVirtualThread(downloadTask);
        });
        dialog.setOnHidden(event -> {
            cancelPreview();
            if (downloadTask != null) downloadTask.cancel();
        });
        return dialog.showAndWait();
    }

    private void installNavigation(StackPane map) {
        map.setOnMousePressed(event -> {
            if (event.getButton() != MouseButton.PRIMARY) return;
            cancelPreview();
            dragStartX = event.getX();
            dragStartY = event.getY();
            dragCenterX = centerX;
            dragCenterY = centerY;
            dragStartTranslateX = preview.getTranslateX();
            dragStartTranslateY = preview.getTranslateY();
            preview.setCursor(Cursor.CLOSED_HAND);
        });
        map.setOnMouseDragged(event -> {
            double deltaX = event.getX() - dragStartX;
            double deltaY = event.getY() - dragStartY;
            double metresPerPixel = widthMetres / PREVIEW_WIDTH;
            centerX = dragCenterX - deltaX * metresPerPixel;
            centerY = dragCenterY + deltaY * metresPerPixel;
            preview.setTranslateX(dragStartTranslateX + deltaX);
            preview.setTranslateY(dragStartTranslateY + deltaY);
            if (automaticResolution.isSelected()) updateOptimalResolution();
            refreshLabels();
        });
        map.setOnMouseReleased(event -> {
            preview.setCursor(Cursor.OPEN_HAND);
            if (event.getButton() == MouseButton.PRIMARY) {
                schedulePreviewLoad();
            }
        });
        map.setOnScroll(event -> {
            double previousWidthMetres = widthMetres;
            double pointerOffsetX = event.getX() - PREVIEW_WIDTH / 2.0;
            double pointerOffsetY = event.getY() - PREVIEW_HEIGHT / 2.0;
            double zoomFactor = event.getDeltaY() > 0 ? 0.75 : 1.3333333333;
            widthMetres *= zoomFactor;
            widthMetres = Math.max(100, Math.min(50_000, widthMetres));
            double widthChange = previousWidthMetres - widthMetres;
            centerX += pointerOffsetX * widthChange / PREVIEW_WIDTH;
            centerY -= pointerOffsetY * widthChange / PREVIEW_WIDTH;
            double visualScale = previousWidthMetres / widthMetres;
            preview.setTranslateX(pointerOffsetX
                    - visualScale * (pointerOffsetX - preview.getTranslateX()));
            preview.setTranslateY(pointerOffsetY
                    - visualScale * (pointerOffsetY - preview.getTranslateY()));
            preview.setScaleX(preview.getScaleX() * visualScale);
            preview.setScaleY(preview.getScaleY() * visualScale);
            if (automaticResolution.isSelected()) updateOptimalResolution();
            refreshLabels();
            schedulePreviewLoad();
            event.consume();
        });
    }

    private void schedulePreviewLoad() {
        cancelPreview();
        previewLoadDebounce.setOnFinished(event -> loadPreview());
        previewLoadDebounce.playFromStart();
    }

    private BaseMapBounds bounds() {
        double heightMetres = widthMetres * PREVIEW_HEIGHT / PREVIEW_WIDTH;
        return new BaseMapBounds(
                centerX - widthMetres / 2,
                centerY - heightMetres / 2,
                centerX + widthMetres / 2,
                centerY + heightMetres / 2
        );
    }

    private BaseMapBounds previewBounds() {
        double previewWidthMetres = widthMetres * PREVIEW_BUFFER_FACTOR;
        double previewHeightMetres = previewWidthMetres * PREVIEW_HEIGHT / PREVIEW_WIDTH;
        return new BaseMapBounds(
                centerX - previewWidthMetres / 2,
                centerY - previewHeightMetres / 2,
                centerX + previewWidthMetres / 2,
                centerY + previewHeightMetres / 2
        );
    }

    private int[] outputDimensions() {
        double pixelsPerMetre = Double.parseDouble(pixelsPerMetreField.getText().trim().replace(',', '.'));
        if (!Double.isFinite(pixelsPerMetre) || pixelsPerMetre <= 0) {
            throw new IllegalArgumentException("Eraldusvõime peab olema positiivne arv.");
        }
        BaseMapBounds bounds = bounds();
        int width = Math.max(1, (int) Math.round(bounds.widthMetres() * pixelsPerMetre));
        int height = Math.max(1, (int) Math.round(bounds.heightMetres() * pixelsPerMetre));
        if (width > MaaAmetWmsClient.MAX_DIMENSION || height > MaaAmetWmsClient.MAX_DIMENSION
                || (long) width * height > MaaAmetWmsClient.MAX_PIXELS) {
            throw new IllegalArgumentException("Valitud ala ja eraldusvõime annavad liiga suure pildi. "
                    + "Vähenda ala või pikslite arvu meetri kohta.");
        }
        return new int[]{width, height};
    }

    private void updateOptimalResolution() {
        BaseMapBounds bounds = bounds();
        double byWidth = MaaAmetWmsClient.MAX_DIMENSION / bounds.widthMetres();
        double byHeight = MaaAmetWmsClient.MAX_DIMENSION / bounds.heightMetres();
        double byPixels = Math.sqrt(MaaAmetWmsClient.MAX_PIXELS
                / (bounds.widthMetres() * bounds.heightMetres()));
        double optimal = Math.min(25.0, Math.min(byWidth, Math.min(byHeight, byPixels))) * 0.98;
        optimal = Math.max(0.1, Math.floor(optimal * 100.0) / 100.0);
        pixelsPerMetreField.setText(String.format(java.util.Locale.ROOT, "%.2f", optimal));
    }

    private void refreshLabels() {
        BaseMapBounds bounds = bounds();
        areaLabel.setText(String.format("%.0f × %.0f m", bounds.widthMetres(), bounds.heightMetres()));
        try {
            int[] dimensions = outputDimensions();
            double megapixels = (long) dimensions[0] * dimensions[1] / 1_000_000.0;
            outputLabel.setText(String.format("%d × %d px (%.1f MP), kaks pilti", dimensions[0], dimensions[1], megapixels));
            UiTheme.state(outputLabel, "invalid", false);
        } catch (RuntimeException exception) {
            outputLabel.setText(exception.getMessage());
            UiTheme.state(outputLabel, "invalid", true);
        }
    }

    private void cancelPreview() {
        previewLoadDebounce.stop();
        if (previewTask != null) previewTask.cancel();
        previewTask = null;
        previewStatus.setVisible(false);
    }

    private void loadPreview() {
        cancelPreview();
        var area = previewBounds();
        var style = regularMapStyle.getValue();
        boolean ortho = orthophotoPreviewButton.isSelected();
        previewStatus.setText("Laadin eelvaadet");
        previewStatus.setVisible(true);
        var task = new Task<Image>() {
            @Override protected Image call() throws IOException, InterruptedException {
                int width = (int) (PREVIEW_WIDTH * PREVIEW_BUFFER_FACTOR);
                int height = (int) (PREVIEW_HEIGHT * PREVIEW_BUFFER_FACTOR);
                byte[] data = ortho ? client.downloadOrthophotoPreview(area, width, height)
                        : client.downloadPreview(area, width, height, style);
                return new Image(new ByteArrayInputStream(data));
            }
        };
        previewTask = task;
        task.setOnSucceeded(event -> {
            if (previewTask != task) return;
            preview.setImage(task.getValue());
            preview.setTranslateX(0);
            preview.setTranslateY(0);
            preview.setScaleX(1);
            preview.setScaleY(1);
            previewStatus.setVisible(false);
        });
        task.setOnFailed(event -> {
            if (previewTask == task) previewStatus.setText("Eelvaade ebaõnnestus. " + task.getException().getMessage());
        });
        Thread.startVirtualThread(task);
    }

    private static void showError(String title, String message) {
        Alert alert = UiTheme.dialog(new Alert(Alert.AlertType.ERROR));
        alert.setTitle(title);
        alert.setHeaderText(title);
        alert.setContentText(message == null ? "Tundmatu viga." : message);
        alert.showAndWait();
    }
}
