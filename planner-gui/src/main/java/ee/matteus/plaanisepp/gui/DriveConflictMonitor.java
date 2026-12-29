package ee.matteus.plaanisepp.gui;

import javafx.animation.PauseTransition;
import javafx.concurrent.Task;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.util.Duration;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Only the open working copy is watched. All UI state is confined to the JavaFX thread. */
final class DriveConflictMonitor {
    private final PauseTransition timer = new PauseTransition(Duration.seconds(15));
    private final Label message = new Label();
    private final HBox bar;
    private final Supplier<String> token;
    private Task<List<SharedDriveCatalog.PlanRef>> pending;
    private List<SharedDriveCatalog.PlanRef> branches = List.of();
    private final Button otherButton = new Button();
    private List<SharedDriveCatalog.PlanRef> others = List.of();
    private File file;
    private String address = "";

    DriveConflictMonitor(Supplier<String> token, Consumer<List<SharedDriveCatalog.PlanRef>> compare,
                         Consumer<List<SharedDriveCatalog.PlanRef>> openOther, Runnable showCatalog) {
        this.token = token;
        var compareButton = new Button("Võrdle versioone…");
        var catalogButton = new Button("Ava tiimi plaanid");
        catalogButton.setOnAction(event -> showCatalog.run());
        message.setWrapText(true);
        otherButton.setOnAction(event -> openOther.accept(others));
        bar = new HBox(10, message, otherButton, compareButton, catalogButton);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("conflict-notice");
        bar.managedProperty().bind(bar.visibleProperty());
        bar.setVisible(false);
        UiTheme.install(bar);
        timer.setOnFinished(event -> check());
        compareButton.setOnAction(event -> compare.accept(branches));
    }

    HBox bar() {
        return bar;
    }

    void track(File current, String catalogAddress) {
        if (java.util.Objects.equals(file, current) && address.equals(catalogAddress)) return;
        suspend();
        file = current;
        address = catalogAddress;
        display(List.of());
        check();
    }

    void suspend() {
        timer.stop();
        if (pending != null) {
            pending.cancel();
            pending = null;
        }
    }

    void refresh() {
        suspend();
        check();
    }

    private void check() {
        if (file == null || address.isBlank()) return;
        String credential = token.get();
        if (credential == null) {
            display(List.of());
            return;
        }
        var path = file.toPath();
        String origin = address;
        var task = new Task<List<SharedDriveCatalog.PlanRef>>() {
            private String currentId = "";

            @Override
            protected List<SharedDriveCatalog.PlanRef> call() throws IOException, InterruptedException {
                var copy = LocalPlanWorkingCopyRepository.openDefault().findWorkingCopy(path);
                if (copy.isEmpty() || copy.get().cloudRevision() == null) return List.of();
                var source = copy.get().cloudRevision();
                currentId = source.fileId();
                var heads = new SharedDriveCatalog(origin).activeBranches(credential, source);
                return orderedBranches(heads, source.fileId());
            }
        };
        pending = task;
        task.setOnSucceeded(event -> {
            if (pending != task) return;
            pending = null;
            display(task.getValue());
            others = otherBranches(branches, task.currentId);
            otherButton.setText(others.size() == 1 ? "Ava teine haru uues aknas" : "Ava haru uues aknas…");
            if (!branches.isEmpty() && others.size() < branches.size()) {
                message.setText(message.getText() + " Avatud haru " + DriveBranchComparison.branchLabel(task.currentId));
            }
            timer.playFromStart();
        });
        task.setOnFailed(event -> {
            if (pending != task) return;
            pending = null;
            // A failed check is not evidence that someone resolved the conflict.
            if (bar.isVisible()) message.setText("Versioonikonflikt · Uut seisu ei saanud kontrollida.");
            timer.playFromStart();
        });
        Thread.ofVirtual().name("catalog-conflict").start(task);
    }

    static List<SharedDriveCatalog.PlanRef> orderedBranches(List<SharedDriveCatalog.PlanRef> heads, String fileId) {
        if (heads.size() < 2) return List.of();
        return heads.stream().sorted(java.util.Comparator.comparing(ref -> !ref.fileId().equals(fileId))).toList();
    }

    static List<SharedDriveCatalog.PlanRef> otherBranches(List<SharedDriveCatalog.PlanRef> heads, String currentId) {
        return heads.stream().filter(ref -> !ref.fileId().equals(currentId)).toList();
    }

    private void display(List<SharedDriveCatalog.PlanRef> active) {
        branches = active;
        bar.setVisible(!active.isEmpty());
        if (!active.isEmpty()) {
            String count = active.size() == 2 ? "kaks" : Integer.toString(active.size());
            message.setText("Versioonikonflikt · Plaanil on " + count + " aktiivset versiooni. Kõik on pilves alles.");
        }
    }
}
