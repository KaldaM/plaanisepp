package ee.matteus.plaanisepp.core.service;

import ee.matteus.plaanisepp.core.model.AreaObject;
import ee.matteus.plaanisepp.core.model.ConnectorType;
import ee.matteus.plaanisepp.core.model.CustomObject;
import ee.matteus.plaanisepp.core.model.DistributionPanel;
import ee.matteus.plaanisepp.core.model.Equipment;
import ee.matteus.plaanisepp.core.map.BaseMapBounds;
import ee.matteus.plaanisepp.core.model.EventPlan;
import ee.matteus.plaanisepp.core.model.FenceRow;
import ee.matteus.plaanisepp.core.model.InventoryItem;
import ee.matteus.plaanisepp.core.model.LineObject;
import ee.matteus.plaanisepp.core.model.MarkerObject;
import ee.matteus.plaanisepp.core.model.Position;
import ee.matteus.plaanisepp.core.model.PowerOutlet;
import ee.matteus.plaanisepp.core.model.PowerSource;
import ee.matteus.plaanisepp.core.model.Tent;
import ee.matteus.plaanisepp.core.model.TextObject;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PlanObjectTransferTest {
    private final PlanObjectTransfer transfer = new PlanObjectTransfer();
    private final EventPlan source = new EventPlan("Lähteplaan");
    private final EventPlan target = new EventPlan("Sihtplaan");
    private final Position at = new Position(300, 400);

    @Test
    void anotherWindowGetsAnIndependentSnapshotOfOnlyTheSelectedObjects() throws Exception {
        var tent = new Tent("tent", "Toidutelk", new Position(10, 20));
        tent.setColorHex("#001122");
        tent.setSizeMeters(6, 3);
        tent.setRotationDegrees(30);
        tent.setGroupName("Toit");
        tent.setNotes("Õhtul\nKöök");
        tent.setLocked(true);
        tent.addInventoryItem(new InventoryItem("Laud", 2, "pikk"));
        tent.addEquipment(new Equipment("old", "Ahi", 600, "cable"));
        source.addObject(tent);
        source.addObject(new Tent("unrelated", "Private tent", at));
        source.setMapImagePath("/private/image.png");
        byte[] bytes = transfer.copy(source, List.of(tent));
        String raw = new String(bytes, StandardCharsets.ISO_8859_1);
        assertFalse(raw.contains("Private tent"));
        assertFalse(raw.contains("/private/image.png"));
        tent.rename("Muudetud");
        var copy = (Tent) new PlanObjectTransfer().paste(bytes, target, at, false).getFirst();
        assertEquals("Toidutelk", copy.name());
        assertEquals(at, copy.position());
        assertEquals(6, copy.widthMeters());
        assertEquals(3, copy.heightMeters());
        assertEquals(30, copy.rotationDegrees());
        assertEquals("#001122", copy.colorHex());
        assertEquals("Toit", copy.groupName());
        assertEquals("Õhtul\nKöök", copy.notes());
        assertFalse(copy.locked());
        assertEquals(2, copy.inventoryItems().getFirst().quantity());
        assertEquals(600, copy.equipment().getFirst().requiredWatts());
        assertNotEquals("old", copy.equipment().getFirst().id());
        assertEquals("", copy.equipment().getFirst().powerConnectionId());
        target.addObject(copy);
        var second = transfer.paste(bytes, target, at, false).getFirst();
        assertEquals("Toidutelk koopia", second.name());
        target.addObject(second);
        assertEquals("Toidutelk koopia 2", transfer.paste(bytes, target, at, false).getFirst().name());
        assertNotEquals(copy.id(), second.id());
        assertNotEquals(tent.id(), copy.id());
        assertEquals(2, source.objects().size());
        assertTrue(tent.locked());
    }

    @Test
    void keyboardPasteOnTheSameMapKeepsCoordinatesEvenWithAnotherViewAndScale() throws IOException {
        var area = new BaseMapBounds(100, 200, 400, 500);
        source.restoreDownloadedBaseMaps(new byte[]{1}, new byte[]{2}, area, false);
        target.restoreDownloadedBaseMaps(new byte[]{3}, new byte[]{4}, area, true);
        source.setPixelsPerMeter(10);
        target.setPixelsPerMeter(20);
        var tent = new Tent("tent", "Telk", new Position(100, 150));
        var second = new Tent("other", "Telk 2", new Position(40, 190));
        var bytes = transfer.copy(source, List.of(tent, second));
        var pasted = transfer.pasteFromOtherWindow(bytes, target, () -> fail("Vaate keskpunkti pole vaja"), 0);
        assertEquals(new Position(200, 300), pasted.getFirst().position());
        assertEquals(new Position(80, 380), pasted.getLast().position());
        assertEquals(new Position(232, 332),
                transfer.pasteFromOtherWindow(bytes, target, () -> at, 1).getFirst().position());
        var placed = transfer.paste(bytes, target, at, false);
        assertEquals(new Position(at.x() + 120, at.y()), placed.getFirst().position());
        assertEquals(new Position(at.x(), at.y() + 80), placed.getLast().position());
        target.restoreDownloadedBaseMaps(new byte[]{1}, new byte[]{2}, new BaseMapBounds(900, 200, 1200, 500), false);
        assertEquals(at, transfer.pasteFromOtherWindow(transfer.copy(source, List.of(tent)), target,
                () -> at, 0).getFirst().position());
    }

    @Test
    void packagedMapsMatchByContentAndUnrelatedMapsUseVisibleCenter() throws IOException {
        var tent = new Tent("t", "Telk", new Position(10, 30));
        var noMap = transfer.copy(source, List.of(tent));
        assertEquals(at, transfer.pasteFromOtherWindow(noMap, target, () -> at, 0).getFirst().position());
        source.setPackagedMapImage("assets/map.png", new byte[]{1, 2});
        target.setPackagedMapImage("assets/map.png", new byte[]{1, 2});
        var bytes = transfer.copy(source, List.of(tent));
        assertEquals(tent.position(), transfer.pasteFromOtherWindow(bytes, target, () -> at, 0).getFirst().position());
        target.setPackagedMapImage("assets/map.png", new byte[]{3, 4});
        assertEquals(at, transfer.pasteFromOtherWindow(bytes, target, () -> at, 0).getFirst().position());
    }

    @Test
    void preservesRelativeDistancesAndLineGeometryAtAnotherMapScale() throws Exception {
        source.setPixelsPerMeter(10);
        target.setPixelsPerMeter(20);
        var tent = new Tent("t", "Telk", new Position(10, 20));
        var line = new LineObject("l", "Joon", new Position(20, 50));
        line.setPoints(List.of(line.position(), new Position(70, 30)));
        source.addObject(tent);
        source.addObject(line);
        var copies = transfer.paste(transfer.copy(source, source.objects()), target, at, false);
        assertEquals(at, copies.getFirst().position());
        assertEquals(new Position(320, 460), copies.getLast().position());
        assertEquals(List.of(new Position(320, 460), new Position(420, 420)), ((LineObject) copies.getLast()).points());
        assertEquals(new Position(10, 20), tent.position());
    }

    @Test
    void textLinksAreLocalToTheNewSelectionAndOutletsReceiveNewIds() throws Exception {
        var sourceBox = new PowerSource("box", "Elekter", at);
        sourceBox.addOutlet(new PowerOutlet("out", ConnectorType.SCHUKO_230V, 3500));
        var text = new TextObject("info", "Info", at);
        text.setSourceObjectId(sourceBox.id());
        text.setSyncSourceNotes(true);
        source.addObject(text);
        source.addObject(sourceBox);
        var copies = transfer.paste(transfer.copy(source, source.objects()), target, at, false);
        assertEquals(copies.getLast().id(), ((TextObject) copies.getFirst()).sourceObjectId());
        assertNotEquals("out", ((PowerSource) copies.getLast()).outlets().getFirst().id());
        byte[] bytes = transfer.copy(source, List.of(text));
        var standalone = (TextObject) transfer.paste(bytes, target, at, false).getFirst();
        assertTrue(standalone.sourceObjectId().isEmpty());
        assertFalse(standalone.syncSourceNotes());
        var local = (TextObject) transfer.paste(bytes, source, at, true).getFirst();
        assertEquals("Info koopia", local.name());
        assertEquals(sourceBox.id(), local.sourceObjectId());
    }

    @Test
    void aConnectedFenceNetworkIsCopiedOnceWithNewJoints() throws Exception {
        var first = new FenceRow("one", "Aed", new Position(1, 2));
        source.addObject(first);
        var second = new FenceRow("two", "Aed", first.endPosition(source.pixelsPerMeter()));
        source.addObject(second);
        source.setFenceRowJoints(second, first.endJointId(), second.endJointId());
        var rows = transfer.paste(transfer.copy(source, List.of(first, second)), target, at, false);
        assertEquals(2, rows.size());
        assertEquals(3, target.fenceJoints().size());
        var row = (FenceRow) rows.getFirst();
        assertNotEquals(first.startJointId(), row.startJointId());
        assertEquals(at, target.findFenceJoint(row.startJointId()).orElseThrow().position());
        assertEquals(row.endJointId(), ((FenceRow) rows.getLast()).startJointId());
    }

    @Test
    void remainingTypesKeepTheirTypeAndScalePolygonPoints() throws Exception {
        var area = new AreaObject("area", "Lava", at);
        area.setPoints(List.of(at, new Position(330, 400), new Position(330, 410)));
        source.addObject(area);
        source.addObject(new MarkerObject("marker", "Info", at));
        source.addObject(new CustomObject("custom", "Baar", at));
        source.addObject(new DistributionPanel("panel", "Kilp", at));
        target.setPixelsPerMeter(source.pixelsPerMeter() * 2);
        var copies = transfer.paste(transfer.copy(source, source.objects()), target, new Position(0, 0), false);
        assertEquals(source.objects().stream().map(Object::getClass).toList(),
                copies.stream().map(Object::getClass).toList());
        assertEquals(new Position(60, 20), ((AreaObject) copies.getFirst()).points().getLast());
    }

    @Test
    void invalidOrOversizedClipboardDoesNotPartiallyPaste() throws Exception {
        source.addObject(new Tent("a", "A", at));
        source.addObject(new Tent("b", "B", at));
        String valid = new String(transfer.copy(source, source.objects()), StandardCharsets.ISO_8859_1);
        for (String invalid : List.of("random text", valid.replace("object.1.type=TENT", "object.1.type=UNKNOWN"),
                valid.replace("objects.count=2", "objects.count=999999999"),
                valid + "\nobject.1.x=NaN", valid + "\nobject.1.segmentCount=2147483647",
                valid + "\nobject.1.colorHex=broken")) {
            assertThrows(IOException.class, () -> transfer.paste(invalid.getBytes(StandardCharsets.ISO_8859_1), target, at, false));
        }
        assertThrows(IOException.class, () -> transfer.paste(new byte[PlanObjectTransfer.MAX_BYTES + 1], target, at, false));
        assertTrue(target.objects().isEmpty());
        assertTrue(target.fenceJoints().isEmpty());
    }
}
