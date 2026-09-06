package ee.matteus.plaanisepp.core.service;

import ee.matteus.plaanisepp.core.model.*;
import java.util.*;
import java.util.stream.Collectors;

/** Logical objects for selection, search and the sidebar; drawing order remains in objects. */
final class WebViewLegendMapper {
    List<Map<String, Object>> map(EventPlan plan, List<Map<String, Object>> objects) {
        Map<String, Map<String, Object>> byId = objects.stream().collect(Collectors.toMap(o -> (String) o.get("id"), o -> o));
        Map<String, Integer> stones = new InventorySummaryService().summarize(plan).fenceStoneNetworks().stream()
                .collect(Collectors.toMap(InventorySummaryService.FenceStoneNetwork::representativeId,
                        InventorySummaryService.FenceStoneNetwork::totalCount));
        List<Map<String, Object>> entries = new ArrayList<>();
        Set<String> handled = new HashSet<>();
        for (Map<String, Object> drawing : objects) {
            String id = (String) drawing.get("id");
            if (handled.contains(id)) continue;
            PlannerObject source = plan.findObject(id).orElse(null);
            List<String> members = List.of(id);
            if (source instanceof FenceRow row) {
                var network = plan.fenceNetworkRows(row.id()).stream().filter(f -> byId.containsKey(f.id())).toList();
                source = network.getFirst();
                members = network.stream().map(PlannerObject::id).filter(byId::containsKey).toList();
                drawing = byId.get(source.id());
            }
            handled.addAll(members);
            Map<String, Object> entry = new LinkedHashMap<>();
            for (String key : List.of("id", "name", "type", "group", "notes", "inventory", "equipment", "connections",
                    "capacityWatts", "widthMeters", "heightMeters", "lengthMeters", "connector", "lengths")) {
                if (drawing.containsKey(key)) entry.put(key, drawing.get(key));
            }
            entry.put("memberIds", members);
            entry.put("colors", members.stream().map(byId::get).map(o -> o.get("color")).distinct().toList());
            entry.put("visible", members.stream().map(byId::get).anyMatch(o -> Boolean.TRUE.equals(o.get("visible"))));
            entry.put("locked", source != null && source.locked());
            entry.put("groupLocked", source != null && plan.isGroupLocked(source.groupName().isBlank() ? "Määramata" : source.groupName()));
            entry.put("icon", icon(source).strokes());
            entry.put("typeName", typeName(source));
            entry.put("detail", detail(source, plan));
            if (source == null) {
                entry.put("group", "Kaablid");
                entry.put("detail", String.format(Locale.ROOT, "%s · %.1f m%s", drawing.get("connector"), drawing.get("lengthMeters"),
                        ((String) drawing.get("lengths")).isBlank() ? "" : " · " + drawing.get("lengths")));
            } else if (source instanceof FenceRow row) {
                var network = plan.fenceNetworkRows(row.id()).stream().filter(f -> byId.containsKey(f.id())).toList();
                int count = network.stream().mapToInt(FenceRow::segmentCount).sum();
                double length = network.stream().mapToDouble(FenceRow::totalLengthMeters).sum();
                int stoneCount = stones.getOrDefault(row.id(), 0);
                entry.put("segments", count); entry.put("lengthMeters", length); entry.put("stoneCount", stoneCount);
                entry.put("parts", network.size());
                entry.put("detail", String.format(Locale.ROOT, "%d aeda · %.1f m · %d aiakivi · %d osa%s", count, length, stoneCount,
                        network.size(), network.stream().allMatch(FenceRow::highFence) ? " · kõrge 2 m" : ""));
                entry.put("notes", network.stream().map(PlannerObject::notes).filter(n -> !n.isBlank()).distinct().collect(Collectors.joining("\n\n")));
            }
            entries.add(Collections.unmodifiableMap(entry));
        }
        return List.copyOf(entries);
    }

    private WebViewLegendIcon icon(PlannerObject o) {
        return switch (o) {
            case null -> WebViewLegendIcon.CABLE;
            case Tent t -> t.preset() == TentPreset.DJ_TRUCK ? WebViewLegendIcon.MUSIC : WebViewLegendIcon.TENT;
            case DistributionPanel ignored -> WebViewLegendIcon.DISTRIBUTION;
            case PowerSource ignored -> WebViewLegendIcon.POWER;
            case TextObject ignored -> WebViewLegendIcon.TEXT;
            case MarkerObject ignored -> WebViewLegendIcon.MARKER;
            case AreaObject ignored -> WebViewLegendIcon.AREA;
            case FenceRow ignored -> WebViewLegendIcon.FENCE;
            case LineObject ignored -> WebViewLegendIcon.LINE;
            case CustomObject c -> c.shape() == CustomObjectShape.CIRCLE ? WebViewLegendIcon.CIRCLE : WebViewLegendIcon.RECTANGLE;
            default -> WebViewLegendIcon.RECTANGLE;
        };
    }

    private String typeName(PlannerObject o) {
        return switch (o) {
            case null -> "Kaabel";
            case Tent t -> t.preset() == TentPreset.DJ_TRUCK ? "Red Bull DJ Truck" : "Telk";
            case DistributionPanel ignored -> "Alajaotuskilp";
            case PowerSource ignored -> "Elektrikapp";
            case TextObject ignored -> "Tekst";
            case MarkerObject ignored -> "Marker";
            case AreaObject ignored -> "Ala";
            case FenceRow ignored -> "Aiarida";
            case LineObject ignored -> "Joon";
            case CustomObject c -> c.shape().displayName();
            default -> "Objekt";
        };
    }

    private String detail(PlannerObject o, EventPlan plan) {
        return switch (o) {
            case LineObject line -> String.format(Locale.ROOT, "pikkus %.1f m", GeometryCalculator.lineLengthMeters(line.points(), plan.pixelsPerMeter()));
            case AreaObject area -> String.format(Locale.ROOT, "pindala %.1f m² · ümbermõõt %.1f m",
                    GeometryCalculator.polygonAreaSquareMeters(area.points(), plan.pixelsPerMeter()),
                    GeometryCalculator.polygonPerimeterMeters(area.points(), plan.pixelsPerMeter()));
            case CustomObject c -> String.format(Locale.ROOT, "pindala %.1f m² · ümbermõõt %.1f m",
                    GeometryCalculator.customObjectAreaSquareMeters(c), GeometryCalculator.customObjectPerimeterMeters(c));
            case null, default -> "";
        };
    }
}
