package ee.matteus.plaanisepp.core.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import ee.matteus.plaanisepp.core.model.*;
import java.time.Instant;
import java.util.*;

/** Explicit public projection; never serializes domain objects or the pplan format. */
public final class WebViewMapper {
    public static final int SCHEMA_VERSION = 1;
    public enum Profile { ORGANIZER, TECHNICIAN, PERMIT }
    public record WebPlan(int schemaVersion, String name, String profile, String exportedAt, double pixelsPerMeter,
                          Map<String, Object> map, List<Map<String, Object>> objects,
                          List<Map<String, Object>> entries) {}

    public WebPlan map(EventPlan plan, Profile profile, int width, int height, boolean hasMap) {
        Objects.requireNonNull(profile);
        List<Map<String, Object>> objects = new ArrayList<>();
        for (PlanLayerEntry entry : plan.layerOrder()) {
            if (entry.type() == PlanLayerEntry.Type.CABLE) {
                if (profile == Profile.TECHNICIAN) {
                    plan.findPowerConnection(entry.id()).flatMap(c -> cable(plan, c)).ifPresent(objects::add);
                }
                continue;
            }
            PlannerObject o = plan.findObject(entry.id()).orElse(null);
            if (o == null || (profile != Profile.TECHNICIAN && technical(plan, o, new HashSet<>()))) continue;
            if (profile == Profile.PERMIT && !permitVisible(plan, o)) continue;
            objects.add(object(plan, o, profile));
        }
        var entries = new WebViewLegendMapper().map(plan, objects);
        if (profile == Profile.PERMIT) {
            objects = objects.stream().map(this::permitFields).toList();
            entries = entries.stream().map(this::permitFields).toList();
        }
        return new WebPlan(SCHEMA_VERSION, plan.name(), profile.name(), Instant.now().toString(), plan.pixelsPerMeter(),
                Map.of("src", hasMap ? "map.png" : "", "width", width, "height", height), List.copyOf(objects),
                entries);
    }

    // Public package is an allowlist: internal annotations and technical objects never leave core.
    private boolean permitVisible(EventPlan plan, PlannerObject o) {
        if (!visible(plan, o) || o instanceof TextObject || o instanceof PowerSource) return false;
        return switch (o) {
            case Tent ignored -> plan.showTents();
            case CustomObject ignored -> plan.showCustomObjects();
            case MarkerObject ignored -> plan.showMarkerObjects();
            case AreaObject ignored -> plan.showAreaObjects();
            case LineObject ignored -> plan.showLineObjects();
            case FenceRow ignored -> plan.showLineObjects();
            default -> true;
        };
    }

    private Map<String, Object> permitFields(Map<String, Object> source) {
        Set<String> allowed = Set.of("id", "name", "type", "x", "y", "rotation", "opacity", "visible",
                "shape", "width", "height", "color", "anchor", "preset", "widthMeters", "heightMeters",
                "points", "strokeWidth", "lengthMeters", "segments", "adaptive", "symbol",
                "memberIds", "colors", "icon", "typeName", "parts", "label");
        Map<String, Object> result = new LinkedHashMap<>();
        source.forEach((key, value) -> { if (allowed.contains(key)) result.put(key, value); });
        return Collections.unmodifiableMap(result);
    }

    private boolean technical(EventPlan plan, PlannerObject o, Set<String> visited) {
        if (!visited.add(o.id())) return true;
        if (o instanceof PowerSource) return true;
        if (o instanceof TextObject t) {
            if (t.sourceType() == TextObjectSourceType.POWER_OUTLETS) return true;
            return plan.findObject(t.sourceObjectId()).map(source -> technical(plan, source, visited)).orElse(false);
        }
        return false;
    }

    private Map<String, Object> object(EventPlan plan, PlannerObject o, Profile profile) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("id", o.id()); v.put("name", o.name()); v.put("notes", o.notes());
        v.put("x", o.position().x()); v.put("y", o.position().y());
        v.put("rotation", o.rotationDegrees()); v.put("opacity", o.opacity());
        v.put("group", o.groupName());
        v.put("hidden", o.hidden());
        v.put("groupHidden", plan.hiddenGroups().contains(o.groupName().isBlank() ? "Määramata" : o.groupName()));
        v.put("visible", !o.hidden() && !plan.hiddenGroups().contains(o.groupName().isBlank() ? "Määramata" : o.groupName()));
        v.put("shape", "circle"); v.put("width", 24); v.put("height", 24);
        v.put("color", "#2563eb"); v.put("type", "Objekt");
        switch (o) {
            case Tent t -> { size(v, t.widthMeters(), t.heightMeters(), plan.pixelsPerMeter());
                v.put("type", "Telgid"); v.put("shape", "rect"); v.put("anchor", "corner"); v.put("color", t.colorHex()); v.put("preset", t.preset().name()); }
            case CustomObject c -> { size(v, c.widthMeters(), c.heightMeters(), plan.pixelsPerMeter());
                v.put("type", "Kujundid"); v.put("shape", c.shape() == CustomObjectShape.CIRCLE ? "circle" : "rect"); v.put("color", c.colorHex()); }
            case AreaObject a -> { v.put("type", "Alad"); v.put("shape", "polygon"); v.put("points", points(a.points())); v.put("color", a.colorHex()); }
            case LineObject l -> { v.put("type", "Jooned"); v.put("shape", "polyline"); v.put("points", points(l.points())); v.put("strokeWidth", l.widthPixels()); v.put("color", l.colorHex()); }
            case FenceRow f -> { v.put("type", "Aiad"); v.put("shape", "polyline"); v.put("points", points(List.of(f.position(), f.endPosition(plan.pixelsPerMeter()))));
                v.put("color", f.colorHex()); v.put("strokeWidth", f.widthPixels()); v.put("lengthMeters", f.totalLengthMeters()); v.put("segments", f.segmentCount()); }
            case PowerSource s -> { v.put("type", "Elekter"); v.put("adaptive", true); v.put("width", s.sizePixels()); v.put("height", s.sizePixels()); v.put("color", s.colorHex()); v.put("capacityWatts", s.totalCapacityWatts()); }
            case MarkerObject m -> { v.put("type", "Märgid"); v.put("shape", "marker"); v.put("width", 28); v.put("height", 28); v.put("adaptive", true); v.put("symbol", m.markerType().name()); v.put("color", m.colorHex()); }
            case TextObject t -> {
                plan.findObject(t.sourceObjectId()).ifPresent(source -> v.put("dependsOn", List.of(source.id())));
                v.put("type", "Tekstid"); v.put("shape", "text"); v.put("adaptive", true);
                v.put("fontSize", t.fontSize()); v.put("textOpacity", t.textOpacity()); v.put("color", t.colorHex());
                if (t.showReferenceLine()) plan.findObject(t.sourceObjectId()).ifPresent(source ->
                        v.put("reference", List.of(source.position().x() + t.referenceLineSourceOffset().x(),
                                source.position().y() + t.referenceLineSourceOffset().y())));
            }
            default -> throw new IllegalArgumentException("Veebieksport ei toeta objekti: " + o.getClass().getSimpleName());
        }
        if (!(o instanceof TextObject)) v.put("label", label(plan, o));
        if (o instanceof InventoryContainer c) v.put("inventory", c.inventoryItems().stream()
                .map(i -> Map.of("name", i.name(), "quantity", i.quantity(), "notes", i.notes())).toList());
        if (o instanceof EquipmentContainer c) v.put("equipment", c.equipment().stream().map(e -> {
            Map<String, Object> item = new LinkedHashMap<>(); item.put("name", e.name());
            if (profile == Profile.TECHNICIAN) item.put("requiredWatts", e.requiredWatts());
            return item;
        }).toList());
        if (profile == Profile.TECHNICIAN) v.put("connections", plan.findPowerConnectionsForConsumer(o.id()).stream()
                .map(c -> Map.of("source", plan.findObject(c.sourceId()).map(PlannerObject::name).orElse(""),
                        "connector", c.connectorType().name(), "notes", c.cableNotes(), "lengths", c.cableLengthNotes())).toList());
        return Collections.unmodifiableMap(v);
    }

    private Map<String, Object> label(EventPlan plan, PlannerObject o) {
        Position anchor = o.position();
        double dx = 0, dy = -24;
        if (o instanceof PowerSource power) { dx = power.sizePixels() / 2 + 4; dy = -power.sizePixels() / 2; }
        else if (o instanceof MarkerObject) { dx = 34; dy = 4; }
        else if (o instanceof CustomObject) { dx = 16; dy = -12; }
        else if (o instanceof FenceRow fence) {
            Position end = fence.endPosition(plan.pixelsPerMeter());
            anchor = new Position((anchor.x() + end.x()) / 2, (anchor.y() + end.y()) / 2); dx = 8; dy = 8;
        } else if (o instanceof AreaObject || o instanceof LineObject) {
            List<Position> points = o instanceof AreaObject a ? a.points() : ((LineObject) o).points();
            anchor = new Position(points.stream().mapToDouble(Position::x).average().orElse(0), points.stream().mapToDouble(Position::y).average().orElse(0));
            dx = 8; dy = 8;
        }
        Position offset = o.customMapLabelPosition() ? o.mapLabelOffset() : new Position(0, 0);
        return Map.of("x", anchor.x() + offset.x(), "y", anchor.y() + offset.y(),
                "dx", dx, "dy", dy, "fontSize", plan.objectLabelFontSize(), "visible", o.showMapLabel());
    }

    private Optional<Map<String, Object>> cable(EventPlan plan, PowerConnection c) {
        PlannerObject source = plan.findObject(c.sourceId()).orElse(null);
        PlannerObject consumer = plan.findObject(c.consumerId()).orElse(null);
        if (source == null || consumer == null) return Optional.empty();
        List<Position> path = new ArrayList<>();
        path.add(center(source, plan.pixelsPerMeter()));
        path.addAll(c.routePoints());
        Position end = center(consumer, plan.pixelsPerMeter());
        if (consumer instanceof PowerConnectable p) {
            end = new Position(end.x() + p.powerConnectionOffset().x(), end.y() + p.powerConnectionOffset().y());
        }
        path.add(end);
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("id", "cable:" + c.id()); v.put("name", source.name() + " → " + consumer.name());
        v.put("type", "Kaablid"); v.put("shape", "polyline"); v.put("points", points(path));
        v.put("x", path.getFirst().x()); v.put("y", path.getFirst().y());
        v.put("rotation", 0); v.put("group", ""); v.put("notes", c.cableNotes());
        v.put("opacity", plan.cableOpacity(c.id()));
        v.put("hidden", plan.isCableHidden(c.id()) || !plan.showCables() || !plan.showCableType(c.connectorType()));
        v.put("groupHidden", plan.hiddenGroups().contains("plaanisepp_cables"));
        v.put("dependsOn", List.of(source.id(), consumer.id()));
        v.put("visible", plan.showCables() && plan.showCableType(c.connectorType()) && !plan.isCableHidden(c.id())
                && !plan.hiddenGroups().contains("plaanisepp_cables") && visible(plan, source) && visible(plan, consumer));
        v.put("connector", c.connectorType().displayName());
        v.put("lengthMeters", GeometryCalculator.lineLengthMeters(path, plan.pixelsPerMeter()));
        v.put("lengths", c.cableLengthNotes()); v.put("alternative", !c.defaultForConsumer());
        v.put("dashed", c.connectorType() == ConnectorType.SCHUKO_230V);
        v.put("color", switch (c.connectorType()) {
            case SCHUKO_230V -> "#2563eb";
            case INDUSTRIAL_16A -> "#16a34a";
            case INDUSTRIAL_32A -> "#ea580c";
            case INDUSTRIAL_63A -> "#7c3aed";
        });
        v.put("strokeWidth", switch (c.connectorType()) {
            case SCHUKO_230V -> 2.0;
            case INDUSTRIAL_16A -> 2.8;
            case INDUSTRIAL_32A -> 3.6;
            case INDUSTRIAL_63A -> 4.4;
        });
        return Optional.of(Collections.unmodifiableMap(v));
    }

    private static boolean visible(EventPlan plan, PlannerObject o) {
        return !o.hidden() && !plan.hiddenGroups().contains(o.groupName().isBlank() ? "Määramata" : o.groupName());
    }

    // Matches desktop cable anchors: tent centre, area/line bounds centre, other objects' positions.
    private static Position center(PlannerObject o, double scale) {
        if (o instanceof Tent t) return new Position(t.position().x() + t.widthMeters() * scale / 2,
                t.position().y() + t.heightMeters() * scale / 2);
        List<Position> p = switch (o) {
            case AreaObject a -> a.points();
            case LineObject l -> l.points();
            default -> List.of();
        };
        if (p.isEmpty()) return o.position();
        return new Position((p.stream().mapToDouble(Position::x).min().orElseThrow() + p.stream().mapToDouble(Position::x).max().orElseThrow()) / 2,
                (p.stream().mapToDouble(Position::y).min().orElseThrow() + p.stream().mapToDouble(Position::y).max().orElseThrow()) / 2);
    }

    private static List<List<Double>> points(List<Position> points) {
        return points.stream().map(p -> List.of(p.x(), p.y())).toList();
    }
    private static void size(Map<String, Object> v, double w, double h, double scale) {
        v.put("widthMeters", w); v.put("heightMeters", h); v.put("width", w * scale); v.put("height", h * scale);
    }
    public String toJson(WebPlan plan) throws JsonProcessingException {
        return new ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(plan);
    }
}
