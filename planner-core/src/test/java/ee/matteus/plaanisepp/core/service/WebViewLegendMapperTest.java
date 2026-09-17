package ee.matteus.plaanisepp.core.service;

import ee.matteus.plaanisepp.core.model.*;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class WebViewLegendMapperTest {
    @Test void permitLegendSummarizesOnlyExportedFenceNetworkMembers() {
        var plan = new EventPlan("Osaliselt nähtav aed");
        var hidden = new FenceRow("hidden", "Peidetud algus", new Position(0, 0));
        hidden.setSegmentCount(3);
        hidden.setHidden(true);
        var visible = new FenceRow("visible", "Nähtav jätk", hidden.endPosition(plan.pixelsPerMeter()));
        visible.setSegmentCount(2);
        visible.setColorHex("#ff0000");
        var separate = new FenceRow("separate", "Eraldi aed", new Position(200, 100));
        plan.addObject(hidden);
        plan.addObject(visible);
        plan.addObject(separate);
        plan.setFenceRowJoints(visible, hidden.endJointId(), visible.endJointId());

        var result = new WebViewMapper().map(plan, WebViewMapper.Profile.PERMIT, 0, 0, false);

        assertEquals(List.of("visible", "separate"), result.objects().stream().map(o -> o.get("id")).toList());
        assertEquals(2, result.entries().size());
        var network = result.entries().getFirst();
        assertEquals("visible", network.get("id"));
        assertEquals("Nähtav jätk", network.get("name"));
        assertEquals(List.of("visible"), network.get("memberIds"));
        assertEquals(List.of("#ff0000"), network.get("colors"));
        assertEquals(2, network.get("segments"));
        assertEquals(7.0, (double) network.get("lengthMeters"), .000001);
        assertEquals(1, network.get("parts"));
        assertEquals(List.of("separate"), result.entries().get(1).get("memberIds"));
        assertEquals(1, result.entries().get(1).get("segments"));
    }

    @Test void connectedFencesHaveOneIdentityWithoutChangingDrawingOrderOrMergingTouchingRows() {
        var plan = new EventPlan("Aedade kontroll");
        var first = new FenceRow("first", "Toiduala", new Position(100, 100)); first.setSegmentCount(3);
        var second = new FenceRow("second", "Jätk", first.endPosition(plan.pixelsPerMeter())); second.setSegmentCount(2);
        var separate = new FenceRow("separate", "Eraldi", second.position());
        first.setGroupName("Toit"); second.setGroupName("Toit");
        first.setNotes("Värav"); second.setNotes("Teine märkus"); second.setColorHex("#ff0000");
        plan.addObject(first); plan.addObject(second); plan.addObject(separate);
        plan.setFenceRowJoints(second, first.endJointId(), second.endJointId());
        plan.setLayerOrder(List.of(PlanLayerEntry.object("second"), PlanLayerEntry.object("separate"), PlanLayerEntry.object("first")));
        var result = new WebViewMapper().map(plan, WebViewMapper.Profile.ORGANIZER, 0, 0, false);
        assertEquals(List.of("second", "separate", "first"), result.objects().stream().map(o -> o.get("id")).toList());
        assertEquals(2, result.entries().size());
        var network = result.entries().getFirst();
        assertEquals("first", network.get("id")); assertEquals("Toiduala", network.get("name"));
        assertEquals(List.of("first", "second"), network.get("memberIds"));
        assertEquals(5, network.get("segments")); assertEquals(17.5, (double) network.get("lengthMeters"), .000001);
        assertEquals(2, network.get("parts")); assertEquals("Värav\n\nTeine märkus", network.get("notes"));
        assertEquals(2, ((List<?>) network.get("colors")).size());
        assertEquals("Toit", network.get("group"));
        assertEquals(new InventorySummaryService().summarize(plan).fenceStoneNetworks().getFirst().totalCount(), network.get("stoneCount"));
        assertEquals(List.of("separate"), result.entries().get(1).get("memberIds"));
    }

    @Test void legendPreservesDetailsAndOrganizerProfileBoundary() throws Exception {
        var plan = new EventPlan("Legend");
        var tent = new Tent("tent", "Telk", new Position(100, 100)); tent.setGroupName("Korraldajad");
        tent.setLocked(true); tent.addEquipment(new Equipment("Lamp", 5432));
        var panel = new DistributionPanel("panel", "Tehniline kilp", new Position(0, 0));
        var circle = new CustomObject("circle", "Ring", new Position(0, 0)); circle.setShape(CustomObjectShape.CIRCLE);
        plan.addObject(tent); plan.addObject(panel); plan.addObject(circle); plan.setGroupLocked("Korraldajad", true);
        var mapper = new WebViewMapper();
        var organizer = mapper.map(plan, WebViewMapper.Profile.ORGANIZER, 0, 0, false);
        assertEquals(2, organizer.entries().size());
        var entry = organizer.entries().getFirst();
        assertEquals(WebViewLegendIcon.TENT.strokes(), entry.get("icon"));
        assertEquals(true, entry.get("locked")); assertEquals(true, entry.get("groupLocked"));
        String json = mapper.toJson(organizer);
        assertFalse(json.contains("5432")); assertFalse(json.contains("Tehniline kilp"));
        var technician = mapper.map(plan, WebViewMapper.Profile.TECHNICIAN, 0, 0, false);
        assertEquals(WebViewLegendIcon.DISTRIBUTION.strokes(), technician.entries().get(1).get("icon"));
        assertEquals("Alajaotuskilp", technician.entries().get(1).get("typeName"));
        assertEquals(WebViewLegendIcon.CIRCLE.strokes(), technician.entries().get(2).get("icon"));
        assertTrue(((String) technician.entries().get(2).get("detail")).contains("pindala"));
    }
}
