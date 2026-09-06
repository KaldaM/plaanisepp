package ee.matteus.plaanisepp.core.service;

import ee.matteus.plaanisepp.core.model.*;
import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;

/** Deterministic exported plans for the actual browser rendering regression test. */
public final class WebViewBrowserFixture {
    public static void main(String[] args) throws Exception {
        Path folder = Path.of(args[0]); Files.createDirectories(folder);
        EventPlan plan = new EventPlan("Veebivaate kontrollplaan");
        var tent = new Tent("tent", "Korraldajate telk", new Position(500, 350));
        tent.setSizeMeters(12, 8); tent.setRotationDegrees(30);
        tent.addInventoryItem(new InventoryItem("Tool", 4, "sinine")); plan.addObject(tent);
        for (MarkerType type : MarkerType.values()) {
            var marker = new MarkerObject(type.name(), type.displayName(), new Position(250 + type.ordinal() * 90, 220));
            marker.setMarkerType(type); marker.setColorHex(type.defaultColorHex()); plan.addObject(marker);
        }
        var text = new TextObject("text", "Korraldaja juhised", new Position(220, 540));
        text.setNotes("Esimene rida\nTeine rida: võta kaasa töökindad ning kontrolli inventari enne üritust.");
        text.setSourceObjectId("tent"); text.setShowReferenceLine(true); plan.addObject(text);
        var fence = new FenceRow("fence", "Piirdeaed", new Position(200, 470));
        fence.setSegmentCount(12); fence.setColorHex("#dc2626"); plan.addObject(fence);
        var continuation = new FenceRow("fence-continuation", "Piirdeaia jätk", fence.endPosition(plan.pixelsPerMeter()));
        continuation.setSegmentCount(4); continuation.setRotationDegrees(90); continuation.setColorHex("#dc2626");
        plan.addObject(continuation);
        plan.setFenceRowJoints(continuation, fence.endJointId(), continuation.endJointId());
        var line = new LineObject("line", "Roheline joon", new Position(650, 470));
        line.setPoints(List.of(new Position(650, 470), new Position(780, 470), new Position(780, 620)));
        line.setColorHex("#16a34a"); plan.addObject(line);
        for (ConnectorType type : ConnectorType.values()) {
            var source = new PowerSource("power" + type.ordinal(), "Kilp " + type.displayName(), new Position(850, 300 + 80 * type.ordinal()));
            source.setSizePixels(type.ordinal() == 0 ? 48 : 24);
            source.addOutlet(new PowerOutlet("out" + type.ordinal(), type, type.defaultCapacityWatts())); plan.addObject(source);
            var consumer = new Tent("consumer" + type.ordinal(), "Tehnikatelk " + type.ordinal(), new Position(1030, 300 + 80 * type.ordinal()));
            plan.addObject(consumer);
            var cable = plan.connectToPower(source.id(), consumer.id(), type).orElseThrow();
            plan.updateCableNotesForConnection(cable.id(), "Tehniline kaablimärkus");
            plan.updateCableRoutePointsForConnection(cable.id(), List.of(new Position(930, 325 + 80 * type.ordinal())));
        }
        BufferedImage map = new BufferedImage(1200, 900, BufferedImage.TYPE_INT_RGB);
        var g = map.createGraphics(); g.setColor(new Color(239, 243, 246)); g.fillRect(0, 0, 1200, 900);
        g.setColor(new Color(207, 219, 227));
        for (int x = 0; x < 1200; x += 100) g.drawLine(x, 0, x, 900);
        for (int y = 0; y < 900; y += 100) g.drawLine(0, y, 1200, y);
        g.dispose(); var png = new ByteArrayOutputStream(); ImageIO.write(map, "png", png);
        for (var profile : WebViewMapper.Profile.values()) {
            Path out = folder.resolve(profile.name().toLowerCase(Locale.ROOT)); Files.createDirectories(out);
            new WebViewExporter().exportZip(plan, profile, png.toByteArray(), 1200, 900, out.resolve("view.zip"));
            try (var zip = new ZipFile(out.resolve("view.zip").toFile())) {
                for (var e : Collections.list(zip.entries()))
                    Files.copy(zip.getInputStream(e), out.resolve(e.getName()), StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }
}
