package ee.matteus.plaanisepp.core.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import ee.matteus.plaanisepp.core.model.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import static org.junit.jupiter.api.Assertions.*;

class WebViewExporterTest {
    @TempDir Path temp;
    final WebViewMapper mapper = new WebViewMapper();
    final EventPlan plan = new EventPlan("Õhtune üritus");
    WebViewMapper.WebPlan view() { return mapper.map(plan, WebViewMapper.Profile.ORGANIZER, 800, 600, true); }

    @Test void groupVisibilityControlsObjectsAndConnectedCablesWithoutChangingHiddenFlags() {
        for (String group : List.of("Toitlustus", "")) {
            var groupedPlan = new EventPlan("Grupi nähtavus");
            var tent = new Tent("tent", "Telk", new Position(0, 0));
            tent.setGroupName(group);
            var source = new PowerSource("source", "Kilp", new Position(50, 0));
            source.setGroupName("Elekter");
            source.addOutlet(new PowerOutlet("outlet", ConnectorType.SCHUKO_230V, 3500));
            groupedPlan.addObject(tent);
            groupedPlan.addObject(source);
            var connection = groupedPlan.connectToPower(
                    source.id(), tent.id(), ConnectorType.SCHUKO_230V, "outlet").orElseThrow();
            String groupName = group.isBlank() ? "Määramata" : group;

            for (boolean groupHidden : List.of(true, false)) {
                groupedPlan.setGroupHidden(groupName, groupHidden);
                var objects = mapper.map(groupedPlan, WebViewMapper.Profile.TECHNICIAN, 0, 0, false).objects();
                var exportedTent = objects.stream().filter(o -> o.get("id").equals(tent.id())).findFirst().orElseThrow();
                var cable = objects.stream().filter(o -> o.get("id").equals("cable:" + connection.id())).findFirst().orElseThrow();
                assertEquals(groupHidden, exportedTent.get("groupHidden"));
                assertEquals(false, exportedTent.get("hidden"));
                assertEquals(!groupHidden, exportedTent.get("visible"));
                assertEquals(false, cable.get("hidden"));
                assertEquals(false, cable.get("groupHidden"));
                assertEquals(!groupHidden, cable.get("visible"));
                assertEquals(groupHidden ? 0 : 1,
                        mapper.map(groupedPlan, WebViewMapper.Profile.PERMIT, 0, 0, false).objects().size());
            }
        }
    }

    @Test void exportsIndependentVisibilityAndParentDependencies() {
        var tent = new Tent("tent", "Telk", new Position(0, 0));
        tent.setHidden(true);
        var source = new PowerSource("source", "Kilp", new Position(20, 20));
        source.addOutlet(new PowerOutlet("out", ConnectorType.SCHUKO_230V, 3600));
        var text = new TextObject("text", "Inventar", new Position(30, 30));
        text.setSourceObjectId(tent.id()); text.setSourceType(TextObjectSourceType.INVENTORY);
        plan.addObject(tent); plan.addObject(source); plan.addObject(text);
        plan.connectToPower(source.id(), tent.id(), ConnectorType.SCHUKO_230V).orElseThrow();
        var objects = mapper.map(plan, WebViewMapper.Profile.TECHNICIAN, 0, 0, false).objects();
        var cable = objects.stream().filter(o -> o.get("type").equals("Kaablid")).findFirst().orElseThrow();
        assertEquals(List.of("source", "tent"), cable.get("dependsOn"));
        assertEquals(false, cable.get("hidden")); // A hidden parent must not become a permanent cable flag.
        assertEquals(false, cable.get("visible"));
        var annotation = objects.stream().filter(o -> o.get("id").equals("text")).findFirst().orElseThrow();
        assertEquals(List.of("tent"), annotation.get("dependsOn"));
        assertEquals(false, annotation.get("hidden"));
        assertEquals(true, objects.stream().filter(o -> o.get("id").equals("tent")).findFirst().orElseThrow().get("hidden"));
        assertTrue(view().objects().stream().noneMatch(o -> o.get("type").equals("Kaablid")));
    }

    @Test void permitPackageExcludesPrivateDataAndHiddenFenceMembers() throws Exception {
        var tent = new Tent("public-tent", "Avalik telk", new Position(10, 20));
        tent.setNotes("PRIVATE_NOTE"); tent.setGroupName("PRIVATE_GROUP");
        tent.addInventoryItem(new InventoryItem("PRIVATE_INVENTORY", 8, "PRIVATE_ITEM_NOTE"));
        tent.addEquipment(new Equipment("PRIVATE_EQUIPMENT", 999));
        var hidden = new Tent("PRIVATE_HIDDEN_ID", "PRIVATE_HIDDEN_NAME", new Position(20, 30)); hidden.setHidden(true);
        var text = new TextObject("PRIVATE_TEXT_ID", "PRIVATE_TEXT_TITLE", new Position(30, 40));
        var fence = new FenceRow("PRIVATE_FENCE_ID", "PRIVATE_FENCE_NAME", new Position(0, 0)); fence.setHidden(true);
        var continuation = new FenceRow("public-fence", "Avalik aed", fence.endPosition(plan.pixelsPerMeter()));
        continuation.setNotes("PRIVATE_FENCE_NOTE");
        plan.addObject(tent); plan.addObject(hidden); plan.addObject(text); plan.addObject(fence); plan.addObject(continuation);
        plan.setFenceRowJoints(continuation, fence.endJointId(), continuation.endJointId());
        var data = mapper.map(plan, WebViewMapper.Profile.PERMIT, 100, 100, false);
        assertEquals(2, data.objects().size()); assertEquals(2, data.entries().size());
        assertEquals(List.of("public-fence"), data.entries().get(1).get("memberIds"));
        assertEquals(continuation.segmentCount(), data.entries().get(1).get("segments"));
        Path target = temp.resolve("permit.zip");
        new WebViewExporter().exportZip(plan, WebViewMapper.Profile.PERMIT, new byte[0], 0, 0, target);
        try (var zip = new ZipFile(target.toFile())) {
            for (var entry : Collections.list(zip.entries())) {
                String content = new String(zip.getInputStream(entry).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                assertFalse(content.contains("PRIVATE_"));
            }
        }
        plan.setGroupHidden("PRIVATE_GROUP", true);
        assertEquals(1, mapper.map(plan, WebViewMapper.Profile.PERMIT, 0, 0, false).objects().size());
        plan.setGroupHidden("PRIVATE_GROUP", false);
        plan.setShowTents(false);
        assertEquals(1, mapper.map(plan, WebViewMapper.Profile.PERMIT, 0, 0, false).objects().size());
        plan.setShowLineObjects(false);
        assertTrue(mapper.map(plan, WebViewMapper.Profile.PERMIT, 0, 0, false).objects().isEmpty());
        assertEquals("PRIVATE_NOTE", tent.notes()); assertTrue(hidden.hidden());
    }

    @Test void exportsDesktopLabelAnchorsAndCustomOffsetsWithoutGroupText() {
        var tent = new Tent("label-tent", "Telk", new Position(40, 60));
        tent.setMapLabelOffset(new Position(15, -7)); tent.setGroupName("Sisemine grupp");
        plan.addObject(tent);
        var label = (Map<?, ?>) view().objects().getFirst().get("label");
        assertEquals(55.0, label.get("x")); assertEquals(53.0, label.get("y"));
        assertEquals(-24.0, label.get("dy")); assertEquals(plan.objectLabelFontSize(), label.get("fontSize"));
        var publicLabel = mapper.map(plan, WebViewMapper.Profile.PERMIT, 0, 0, false).objects().getFirst().get("label");
        assertEquals(label, publicLabel);
    }

    @Test void exportsVersionAndValidJsonForEmptyAndMaplessPlans() throws Exception {
        var json = new ObjectMapper().readTree(mapper.toJson(mapper.map(plan, WebViewMapper.Profile.ORGANIZER, 0, 0, false)));
        assertEquals(1, json.get("schemaVersion").asInt());
        assertDoesNotThrow(() -> java.time.Instant.parse(json.get("exportedAt").asText()));
        assertEquals("", json.get("map").get("src").asText());
        assertTrue(json.get("objects").isEmpty());
        assertEquals("Õhtune üritus", json.get("name").asText());
    }
    @Test void preservesDifferentGeometryAnchorsAndRotation() {
        plan.setPixelsPerMeter(10);
        Tent tent = new Tent("t", "Telk", new Position(123, 456)); tent.setSizeMeters(3, 6); tent.setRotationDegrees(37);
        CustomObject shape = new CustomObject("c", "Kuju", new Position(-20, 40)); shape.setSizeMeters(2, 4); shape.setRotationDegrees(-15);
        plan.addObject(tent); plan.addObject(shape);
        var t = view().objects().get(0); var c = view().objects().get(1);
        assertEquals(123.0, t.get("x")); assertEquals(456.0, t.get("y")); assertEquals(37.0, t.get("rotation"));
        assertEquals(30.0, t.get("width")); assertEquals(60.0, t.get("height")); assertEquals("corner", t.get("anchor"));
        assertEquals(-20.0, c.get("x")); assertEquals(-15.0, c.get("rotation")); assertFalse(c.containsKey("anchor"));
    }
    @Test void exportsBasicTypesAndAbsolutePoints() {
        var a = new AreaObject("a", "Ala", new Position(10, 20));
        var l = new LineObject("l", "Joon", new Position(10, 20));
        var pts = List.of(new Position(10,20), new Position(70,80), new Position(90,20)); a.setPoints(pts); l.setPoints(pts);
        var f = new FenceRow("f", "Aed", new Position(10,20)); f.setRotationDegrees(90);
        plan.addObject(a); plan.addObject(l); plan.addObject(f); plan.addObject(new MarkerObject("m","WC",new Position(20,30)));
        plan.addObject(new TextObject("x","Tekst",new Position(20,30)));
        assertEquals(5,view().objects().size());
        assertEquals(List.of(List.of(10.0,20.0),List.of(70.0,80.0),List.of(90.0,20.0)),view().objects().get(0).get("points"));
        assertEquals(view().objects().get(0).get("points"),view().objects().get(1).get("points"));
        assertEquals(List.of(List.of(10.0,20.0),List.of(f.endPosition(plan.pixelsPerMeter()).x(),f.endPosition(plan.pixelsPerMeter()).y())),view().objects().get(2).get("points"));
    }
    @Test void organizerOmitsTechnicalDataIncludingLinkedTextButKeepsNotesAndInventory() throws Exception {
        Tent t = new Tent("t","Telk",new Position(1,2)); t.setNotes("Tere\n\"õhtu\" </script>");
        t.addInventoryItem(new InventoryItem("Tool",4,"sinine")); t.addEquipment(new Equipment("Lamp",9876));
        var source = new PowerSource("p","SALAJANE KILP",new Position(0,0));
        var text = new TextObject("x","SALAJANE TEKST",new Position(0,0)); text.setSourceObjectId("p");
        var outlets = new TextObject("out","SALAJASED VÄLJUNDID",new Position(0,0)); outlets.setSourceObjectId("t"); outlets.setSourceType(TextObjectSourceType.POWER_OUTLETS);
        plan.addObject(t);plan.addObject(source);plan.addObject(text);plan.addObject(outlets);
        String json = mapper.toJson(view());
        assertEquals(1,view().objects().size()); assertFalse(json.contains("SALAJANE")); assertFalse(json.contains("9876"));
        assertFalse(json.contains("connections")); assertFalse(json.contains("requiredWatts")); assertFalse(json.contains("capacityWatts"));
        var parsed=new ObjectMapper().readTree(json).get("objects").get(0);
        assertEquals(t.notes(),parsed.get("notes").asText()); assertEquals(4,parsed.get("inventory").get(0).get("quantity").asInt());
        assertEquals("sinine",parsed.get("inventory").get(0).get("notes").asText());
        assertTrue(mapper.toJson(mapper.map(plan,WebViewMapper.Profile.TECHNICIAN,0,0,false)).contains("9876"));
    }
    @Test void zipIsStandaloneAndEscapesHtmlScriptTerminators() throws Exception {
        plan.rename("</script><script>alert(1)</script>");
        Path target=temp.resolve("view.zip");
        new WebViewExporter().exportZip(plan,WebViewMapper.Profile.ORGANIZER,new byte[]{1,2,3},20,30,target);
        try(var zip=new ZipFile(target.toFile())) {
            assertNotNull(zip.getEntry("plan.json")); assertNotNull(zip.getEntry("map.png"));
            String html=new String(zip.getInputStream(zip.getEntry("index.html")).readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
            assertFalse(html.contains(plan.name())); assertTrue(html.contains("data:image/png;base64,AQID"));
            assertFalse(html.contains("fetch(")); assertFalse(html.contains("__PLAN_DATA__"));
        }
        new WebViewExporter().exportZip(new EventPlan("Tühi"),WebViewMapper.Profile.ORGANIZER,new byte[0],0,0,target);
        try(var zip=new ZipFile(target.toFile())) { assertNull(zip.getEntry("map.png")); }
    }

    @Test void technicianExportsConnectionsWhileOrganizerPackageOmitsThem() throws Exception {
        var source = new DistributionPanel("source", "Alajaotuskilp", new Position(30, 40));
        source.addOutlet(new PowerOutlet("outlet", ConnectorType.SCHUKO_230V, 3600));
        var tent = new Tent("tent", "Telk", new Position(100, 200));
        plan.addObject(source); plan.addObject(tent);
        var connection = plan.connectToPower("source", "tent", ConnectorType.SCHUKO_230V, "outlet", "TEHNILINE KAABEL").orElseThrow();
        plan.updateCableLengthNotesForConnection(connection.id(), "2x20");
        String technician = mapper.toJson(mapper.map(plan, WebViewMapper.Profile.TECHNICIAN, 0, 0, false));
        assertTrue(technician.contains("TEHNILINE KAABEL")); assertTrue(technician.contains("2x20"));
        assertTrue(technician.contains("SCHUKO_230V")); assertTrue(technician.contains("3600"));
        Path target = temp.resolve("organizer.zip");
        new WebViewExporter().exportZip(plan, WebViewMapper.Profile.ORGANIZER, new byte[0], 0, 0, target);
        try (var zip = new ZipFile(target.toFile())) {
            for (var entry : Collections.list(zip.entries())) {
                String text = new String(zip.getInputStream(entry).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                assertFalse(text.contains("TEHNILINE KAABEL")); assertFalse(text.contains("2x20"));
                assertFalse(text.contains("Alajaotuskilp")); assertFalse(text.contains("SCHUKO_230V"));
            }
        }
    }

    @Test void exportsCableRouteAnchorsStyleAndLayerOrder() {
        plan.setPixelsPerMeter(10);
        var source = new PowerSource("p", "Kilp", new Position(10, 20));
        source.addOutlet(new PowerOutlet("out", ConnectorType.INDUSTRIAL_32A, 22000));
        var tent = new Tent("t", "Telk", new Position(100, 200));
        tent.setSizeMeters(4, 6); tent.setRotationDegrees(45);
        tent.setPowerConnectionOffset(new Position(7, -8));
        plan.addObject(source); plan.addObject(tent);
        var c = plan.connectToPower("p", "t", ConnectorType.INDUSTRIAL_32A).orElseThrow();
        plan.updateCableRoutePointsForConnection(c.id(), List.of(new Position(70, 80)));
        plan.setLayerOrder(List.of(PlanLayerEntry.object("p"), PlanLayerEntry.cable(c.id()), PlanLayerEntry.object("t")));
        var web = mapper.map(plan, WebViewMapper.Profile.TECHNICIAN, 0, 0, false);
        var cable = web.objects().get(1);
        assertEquals("Kaablid", cable.get("type"));
        assertEquals(List.of(List.of(10.0, 20.0), List.of(70.0, 80.0), List.of(127.0, 222.0)), cable.get("points"));
        assertEquals("#ea580c", cable.get("color")); assertEquals(3.6, cable.get("strokeWidth"));
        plan.setCableHidden(c.id(), true);
        assertEquals(false, mapper.map(plan, WebViewMapper.Profile.TECHNICIAN, 0, 0, false).objects().get(1).get("visible"));
        assertEquals(1, view().objects().size());
    }

    @Test void exportsAdaptiveSymbolsTextBodyAndLineColors() {
        var marker = new MarkerObject("m", "Turva", new Position(12, 34)); marker.setMarkerType(MarkerType.SECURITY);
        var text = new TextObject("x", "Pealkiri", new Position(40, 50)); text.setNotes("Esimene rida\nTeine rida"); text.setTextOpacity(.6);
        var line = new LineObject("l", "Joon", new Position(0, 0)); line.setColorHex("#ff00ff");
        var fence = new FenceRow("f", "Aed", new Position(0, 0)); fence.setColorHex("#00ffff");
        var source = new PowerSource("p", "Suur kilp", new Position(60, 70)); source.setSizePixels(48);
        for (var o : List.of(marker, text, line, fence, source)) plan.addObject(o);
        var objects = mapper.map(plan, WebViewMapper.Profile.TECHNICIAN, 0, 0, false).objects();
        assertEquals("marker", objects.get(0).get("shape")); assertEquals("SECURITY", objects.get(0).get("symbol"));
        assertEquals(28, objects.get(0).get("width")); assertEquals(true, objects.get(0).get("adaptive"));
        assertEquals(text.notes(), objects.get(1).get("notes")); assertEquals(.6, objects.get(1).get("textOpacity"));
        assertEquals("#ff00ff", objects.get(2).get("color")); assertEquals("#00ffff", objects.get(3).get("color"));
        assertEquals(48.0, objects.get(4).get("width")); assertEquals(true, objects.get(4).get("adaptive"));
    }

    @Test void preservesLayerOrderVisibilityAndLiteralTemplateMarkers() throws Exception {
        var first = new Tent("first", "__MAP_DATA__", new Position(10, 20));
        var second = new Tent("second", "Teine", new Position(20, 30));
        second.setHidden(true);
        plan.addObject(first); plan.addObject(second);
        plan.setLayerOrder(List.of(PlanLayerEntry.object("second"), PlanLayerEntry.object("first")));
        assertEquals("second", view().objects().getFirst().get("id"));
        assertEquals(false, view().objects().getFirst().get("visible"));
        Path target = temp.resolve("literal.zip");
        new WebViewExporter().exportZip(plan, WebViewMapper.Profile.ORGANIZER, new byte[0], 0, 0, target);
        try (var zip = new ZipFile(target.toFile())) {
            String html = new String(zip.getInputStream(zip.getEntry("index.html")).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(html.contains("__MAP_DATA__"));
        }
    }
}
