package ee.matteus.plaanisepp.core.service;

import ee.matteus.plaanisepp.core.model.EventPlan;
import ee.matteus.plaanisepp.core.model.FenceRow;
import ee.matteus.plaanisepp.core.model.PlannerObject;
import ee.matteus.plaanisepp.core.model.Position;
import ee.matteus.plaanisepp.core.model.TextObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.function.Supplier;

/** A clipboard snapshot contains only selected objects and their fence joints, never the map or plan metadata. */
public final class PlanObjectTransfer {
    public static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final int MAX_OBJECTS = 5000;
    private static final String FORMAT = "plaanisepp-objects-v1";
    private static final Set<String> TYPES = Set.of("TENT", "POWER_SOURCE", "DISTRIBUTION_PANEL",
            "CUSTOM_OBJECT", "TEXT_OBJECT", "MARKER_OBJECT", "AREA_OBJECT", "FENCE_ROW", "LINE_OBJECT");
    private final PlanFileService files = new PlanFileService();
    private final PlanFactory factory = new PlanFactory();

    public byte[] copy(EventPlan source, List<PlannerObject> selection) throws IOException {
        var objects = new LinkedHashSet<PlannerObject>();
        for (var object : selection) {
            if (objects.add(object) && object instanceof FenceRow row) {
                objects.addAll(source.fenceNetworkRows(row.id()));
            }
        }
        if (objects.isEmpty() || objects.size() > MAX_OBJECTS) throw invalid();
        var data = new Properties();
        data.setProperty("format", FORMAT);
        data.setProperty("mapKey", mapKey(source));
        data.setProperty("pixelsPerMeter", Double.toString(source.pixelsPerMeter()));
        data.setProperty("objects.count", Integer.toString(objects.size()));
        int index = 0;
        for (var object : objects) {
            String prefix = "object." + index++ + ".";
            files.writeObject(data, prefix, object);
            if (object instanceof FenceRow row) {
                for (String id : List.of(row.startJointId(), row.endJointId())) {
                    var point = source.findFenceJoint(id).orElseThrow().position();
                    data.setProperty("joint." + id + ".x", Double.toString(point.x()));
                    data.setProperty("joint." + id + ".y", Double.toString(point.y()));
                }
            }
        }
        var output = new ByteArrayOutputStream();
        data.store(output, null);
        if (output.size() > MAX_BYTES) throw new IOException("Valik on lõikelaua jaoks liiga suur.");
        return output.toByteArray();
    }

    /** Decode and position the complete selection before changing the destination plan. */
    public List<PlannerObject> paste(byte[] bytes, EventPlan target, Position anchor, boolean samePlan) throws IOException {
        return paste(readSelection(bytes), target, anchor, samePlan, 0);
    }

    /** Ctrl+V in a different window keeps the map position when the coordinate frames match. */
    public List<PlannerObject> pasteFromOtherWindow(byte[] bytes, EventPlan target,
                                                     Supplier<Position> visibleCenter, int pasteCount) throws IOException {
        var data = readSelection(bytes);
        String key = data.getProperty("mapKey", "");
        boolean aligned = !key.isBlank() && key.equals(mapKey(target));
        return paste(data, target, aligned ? null : visibleCenter.get(), false, pasteCount * 32.0);
    }

    private static String mapKey(EventPlan plan) throws IOException {
        var bounds = plan.downloadedMapBounds();
        if (bounds != null) {
            // The regular map and orthophoto share the same ground coordinates.
            return "bounds:" + bounds.minX() + "," + bounds.minY() + "," + bounds.maxX() + "," + bounds.maxY();
        }
        if (plan.mapImagePath().isBlank()) return "";
        // Package entry names repeat across unrelated plans. Keep paths and image bytes off the clipboard.
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            if (plan.hasPackagedMapImage()) {
                digest.update(plan.packagedMapImage());
            } else {
                if (plan.mapImagePath().startsWith("package:/")) return "";
                digest.update(plan.mapImagePath().getBytes(StandardCharsets.UTF_8));
            }
            return (plan.hasPackagedMapImage() ? "image:" : "path:") + HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException failure) {
            throw new IOException("Kaardi tunnust ei saanud arvutada.", failure);
        }
    }

    private Properties readSelection(byte[] bytes) throws IOException {
        if (bytes.length > MAX_BYTES) throw invalid();
        var data = new Properties();
        data.load(new ByteArrayInputStream(bytes));
        if (!FORMAT.equals(data.getProperty("format"))) throw invalid();
        return data;
    }

    private List<PlannerObject> paste(Properties data, EventPlan target, Position anchor, boolean samePlan,
                                      double shift) throws IOException {
        int count = Integer.parseInt(data.getProperty("objects.count", "0"));
        if (count < 1 || count > MAX_OBJECTS) throw invalid();
        var ids = new HashMap<String, String>();
        for (int i = 0; i < count; i++) {
            String prefix = "object." + i + ".";
            String id = data.getProperty(prefix + "id", "");
            if (id.isBlank() || ids.put(id, factory.newId()) != null
                    || !TYPES.contains(data.getProperty(prefix + "type", ""))) throw invalid();
        }
        // Clipboard content may have been supplied by a different program.
        long entries = 0;
        long segments = 0;
        for (String key : data.stringPropertyNames()) {
            if (key.endsWith(".count")) {
                int size = Integer.parseInt(data.getProperty(key));
                if (size < 0 || (entries += size) > data.size()) throw invalid();
            } else if (key.endsWith(".segmentCount")) {
                int size = Integer.parseInt(data.getProperty(key));
                if (size < 1 || (segments += size) > 50_000) throw invalid();
            } else if (key.endsWith(".colorHex")) {
                if (!data.getProperty(key).matches("#[a-fA-F0-9]{6}([a-fA-F0-9]{2})?")) throw invalid();
            } else if (key.endsWith(".x") || key.endsWith(".y") || key.endsWith("OffsetX") || key.endsWith("OffsetY")
                    || key.endsWith("Meters") || key.endsWith("Degrees") || key.endsWith("Pixels")
                    || key.endsWith("Opacity") || key.endsWith(".opacity") || key.endsWith(".fontSize")) {
                number(data, key);
            } else if (key.endsWith(".powerConnectionId")) {
                data.remove(key);
            } else if (key.endsWith(".id") && (key.contains(".equipment.") || key.contains(".outlet."))) {
                data.setProperty(key, factory.newId());
            }
        }

        var usedNames = new java.util.HashSet<String>();
        for (var existing : target.objects()) {
            if (existing.name() != null) usedNames.add(existing.name().strip());
        }
        var selection = new EventPlan("Lõikelaud");
        var joints = new HashMap<String, String>();
        for (int i = 0; i < count; i++) {
            String prefix = "object." + i + ".";
            data.setProperty(prefix + "id", ids.get(data.getProperty(prefix + "id")));
            var object = files.readObject(data, prefix);
            object.setLocked(false);
            object.setHidden(false);
            String name = object.name() == null ? "" : object.name().strip();
            if (samePlan || usedNames.contains(name)) {
                String base = name.isEmpty() ? "Koopia" : name + " koopia";
                String candidate = base;
                int number = 2;
                while (!usedNames.add(candidate)) candidate = base + " " + number++;
                object.rename(candidate);
            }
            if (object instanceof TextObject text && !text.sourceObjectId().isBlank()) {
                String source = text.sourceObjectId();
                text.setSourceObjectId(ids.getOrDefault(source, samePlan ? source : ""));
            }
            if (object instanceof FenceRow row) {
                row.setJointIds(joint(data, selection, joints, row.startJointId()),
                        joint(data, selection, joints, row.endJointId()));
            }
            selection.addObject(object);
        }
        double factor = target.pixelsPerMeter() / number(data, "pixelsPerMeter");
        double offsetX = shift;
        double offsetY = shift;
        if (anchor != null) {
            double minX = selection.objects().stream().mapToDouble(o -> o.position().x()).min().orElseThrow();
            double minY = selection.objects().stream().mapToDouble(o -> o.position().y()).min().orElseThrow();
            offsetX += anchor.x() - minX * factor;
            offsetY += anchor.y() - minY * factor;
        }
        selection.transformPixelGeometry(factor, offsetX, offsetY);
        selection.fenceJoints().forEach(target::addFenceJoint);
        selection.objects().forEach(target::addObject);
        return selection.objects();
    }

    private String joint(Properties data, EventPlan selection, Map<String, String> joints, String id) throws IOException {
        if (id.isBlank()) throw invalid();
        if (!joints.containsKey(id)) {
            var point = new Position(number(data, "joint." + id + ".x"), number(data, "joint." + id + ".y"));
            joints.put(id, selection.createFenceJoint(point));
        }
        return joints.get(id);
    }

    private double number(Properties data, String key) throws IOException {
        double value = Double.parseDouble(data.getProperty(key, "NaN"));
        if (!Double.isFinite(value)) throw invalid();
        return value;
    }

    private IOException invalid() {
        return new IOException("Lõikelaual olev objektivalik on vigane või liiga suur.");
    }
}
