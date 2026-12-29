package ee.matteus.plaanisepp.gui;

import ee.matteus.plaanisepp.core.model.EventPlan;
import ee.matteus.plaanisepp.core.model.PlannerObject;
import ee.matteus.plaanisepp.core.model.Position;
import ee.matteus.plaanisepp.core.service.PlanObjectTransfer;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.DataFormat;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

final class PlanObjectClipboard {
    private static final DataFormat FORMAT = new DataFormat("application/x-plaanisepp-objects-v1");
    private final PlanObjectTransfer transfer = new PlanObjectTransfer();
    private byte[] localCopy;
    private byte[] lastPasted;
    private Position localOrigin;
    private int pasteCount;

    void copy(EventPlan plan, List<PlannerObject> objects) throws IOException {
        byte[] bytes = transfer.copy(plan, objects);
        var content = new ClipboardContent();
        content.put(FORMAT, ByteBuffer.wrap(bytes));
        if (!Clipboard.getSystemClipboard().setContent(content)) {
            throw new IOException("Valikut ei saanud lõikelauale kopeerida.");
        }
        localCopy = bytes;
        localOrigin = new Position(
                objects.stream().mapToDouble(o -> o.position().x()).min().orElseThrow(),
                objects.stream().mapToDouble(o -> o.position().y()).min().orElseThrow());
        pasteCount = 0;
    }

    void resetForNewPlan() {
        localCopy = null;
        lastPasted = null;
        pasteCount = 0;
    }

    boolean hasObjects() {
        return Clipboard.getSystemClipboard().hasContent(FORMAT);
    }

    List<PlannerObject> paste(EventPlan plan, Position at, Supplier<Position> visibleCenter) throws IOException {
        Object content = Clipboard.getSystemClipboard().getContent(FORMAT);
        if (!(content instanceof ByteBuffer buffer) || buffer.remaining() > PlanObjectTransfer.MAX_BYTES) {
            throw new IOException("Lõikelaual puudub sobiv Plaanisepa objektivalik.");
        }
        byte[] bytes = new byte[buffer.remaining()];
        buffer.duplicate().get(bytes);
        boolean local = Arrays.equals(localCopy, bytes);
        if (!Arrays.equals(lastPasted, bytes)) pasteCount = 0;
        List<PlannerObject> result;
        if (at != null) {
            result = transfer.paste(bytes, plan, at, local);
        } else if (local) {
            double shift = 32.0 * (pasteCount + 1);
            result = transfer.paste(bytes, plan, new Position(localOrigin.x() + shift, localOrigin.y() + shift), true);
            pasteCount++;
        } else {
            result = transfer.pasteFromOtherWindow(bytes, plan, visibleCenter, pasteCount);
            pasteCount++;
        }
        lastPasted = bytes;
        return result;
    }
}
