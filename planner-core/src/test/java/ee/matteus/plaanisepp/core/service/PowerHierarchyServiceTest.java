package ee.matteus.plaanisepp.core.service;

import ee.matteus.plaanisepp.core.model.ConnectorType;
import ee.matteus.plaanisepp.core.model.Equipment;
import ee.matteus.plaanisepp.core.model.EventPlan;
import ee.matteus.plaanisepp.core.model.Position;
import ee.matteus.plaanisepp.core.model.PowerConnection;
import ee.matteus.plaanisepp.core.model.PowerOutlet;
import ee.matteus.plaanisepp.core.model.PowerSource;
import ee.matteus.plaanisepp.core.model.Tent;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PowerHierarchyServiceTest {
    @Test
    void assignsEquipmentAndDemandToDefaultAndAlternativeConnectionsConsistently() {
        EventPlan plan = new EventPlan("Seadmete ühendused");
        PowerSource source = new PowerSource("source", "Kilp", new Position(0, 0));
        source.addOutlet(new PowerOutlet("default-outlet", ConnectorType.SCHUKO_230V, 3500));
        source.addOutlet(new PowerOutlet("alternative-outlet", ConnectorType.SCHUKO_230V, 3500));
        Tent tent = new Tent("tent", "Telk", new Position(50, 0));
        Equipment automatic = new Equipment("automatic", "Valgusti", 100);
        Equipment explicitDefault = new Equipment("explicit-default", "Külmik", 200);
        Equipment alternative = new Equipment("alternative", "Kohvimasin", 500);
        tent.addEquipment(automatic);
        tent.addEquipment(explicitDefault);
        tent.addEquipment(alternative);
        plan.addObject(source);
        plan.addObject(tent);
        PowerConnection defaultConnection = plan.connectToPower(
                source.id(), tent.id(), ConnectorType.SCHUKO_230V, "default-outlet").orElseThrow();
        PowerConnection alternativeConnection = plan.addAlternativePowerConnection(
                source.id(), tent.id(), ConnectorType.SCHUKO_230V, "alternative-outlet").orElseThrow();
        explicitDefault.assignPowerConnection(defaultConnection.id());
        alternative.assignPowerConnection(alternativeConnection.id());

        PowerHierarchyService.SourceRow result = new PowerHierarchyService().summarize(plan).sources().getFirst();
        PowerHierarchyService.ConsumerRow defaultRow = result.outlets().getFirst().consumers().getFirst();
        PowerHierarchyService.ConsumerRow alternativeRow = result.outlets().get(1).consumers().getFirst();

        assertEquals(List.of("automatic", "explicit-default"), defaultRow.equipment().stream()
                .map(PowerHierarchyService.EquipmentRow::id).toList());
        assertEquals(List.of("alternative"), alternativeRow.equipment().stream()
                .map(PowerHierarchyService.EquipmentRow::id).toList());
        assertEquals(300, defaultRow.usedWatts());
        assertEquals(500, alternativeRow.usedWatts());
        assertEquals(800, result.usedWatts());
        assertEquals(300, plan.powerDemandWatts(defaultConnection));
        assertEquals(500, plan.powerDemandWatts(alternativeConnection));
    }

    @Test
    void numbersInterleavedOutletTypesIndependentlyForEachSource() {
        EventPlan plan = new EventPlan("Väljundite nummerdus");
        PowerSource first = new PowerSource("first", "Esimene kilp", new Position(0, 0));
        first.addOutlet(new PowerOutlet("schuko-1", ConnectorType.SCHUKO_230V, 3500));
        first.addOutlet(new PowerOutlet("industrial-1", ConnectorType.INDUSTRIAL_16A, 11000));
        first.addOutlet(new PowerOutlet("schuko-2", ConnectorType.SCHUKO_230V, 3500));
        first.addOutlet(new PowerOutlet("industrial-2", ConnectorType.INDUSTRIAL_16A, 11000));
        first.addOutlet(new PowerOutlet("industrial-32", ConnectorType.INDUSTRIAL_32A, 22000));
        PowerSource second = new PowerSource("second", "Teine kilp", new Position(100, 0));
        second.addOutlet(new PowerOutlet("second-industrial", ConnectorType.INDUSTRIAL_16A, 11000));
        second.addOutlet(new PowerOutlet("second-schuko", ConnectorType.SCHUKO_230V, 3500));
        plan.addObject(first);
        plan.addObject(second);
        plan.addObject(new PowerSource("empty", "Tühi kilp", new Position(200, 0)));

        PowerHierarchyService.Hierarchy hierarchy = new PowerHierarchyService().summarize(plan);

        assertEquals(List.of("schuko-1", "industrial-1", "schuko-2", "industrial-2", "industrial-32"),
                hierarchy.sources().getFirst().outlets().stream()
                        .map(PowerHierarchyService.OutletRow::id).toList());
        assertEquals(List.of(1, 1, 2, 2, 1), hierarchy.sources().getFirst().outlets().stream()
                .map(PowerHierarchyService.OutletRow::typeIndex).toList());
        assertEquals(List.of(1, 1), hierarchy.sources().get(1).outlets().stream()
                .map(PowerHierarchyService.OutletRow::typeIndex).toList());
        assertTrue(hierarchy.sources().get(2).outlets().isEmpty());
    }

    @Test
    void summarizesSourcesOutletsConnectionsEquipmentAndUnconnectedConsumers() {
        EventPlan plan = new EventPlan("Vool");
        PowerSource source = new PowerSource("source", "Põhikapp", new Position(0, 0));
        source.addOutlet(new PowerOutlet("outlet-1", "Lava", ConnectorType.SCHUKO_230V, 3500));
        source.addOutlet(new PowerOutlet("outlet-2", ConnectorType.SCHUKO_230V, 3500));
        Tent connected = new Tent("tent-1", "Kohvik", new Position(20, 0));
        connected.setGroupName("Toitlustus");
        connected.addEquipment(new Equipment("coffee", "Kohvimasin", 1800));
        Tent unconnected = new Tent("tent-2", "Infotelk", new Position(40, 0));
        unconnected.addEquipment(new Equipment("light", "Valgusti", 200));
        plan.addObject(source);
        plan.addObject(connected);
        plan.addObject(unconnected);
        plan.connectToPower(source.id(), connected.id(), ConnectorType.SCHUKO_230V, "outlet-1");

        PowerHierarchyService.Hierarchy hierarchy = new PowerHierarchyService().summarize(plan);

        assertEquals(1, hierarchy.sources().size());
        PowerHierarchyService.SourceRow sourceRow = hierarchy.sources().getFirst();
        assertEquals(1800, sourceRow.usedWatts());
        assertEquals(5200, sourceRow.remainingWatts());
        assertEquals(2, sourceRow.outlets().size());
        assertEquals(1, sourceRow.outlets().getFirst().typeIndex());
        assertEquals(2, sourceRow.outlets().get(1).typeIndex());
        PowerHierarchyService.ConsumerRow consumer = sourceRow.outlets().getFirst().consumers().getFirst();
        assertEquals("Kohvik", consumer.name());
        assertEquals("Toitlustus", consumer.groupName());
        assertEquals(1, consumer.equipment().size());
        assertEquals("Kohvimasin", consumer.equipment().getFirst().name());
        assertEquals(1, hierarchy.unconnectedConsumers().size());
        assertEquals("Infotelk", hierarchy.unconnectedConsumers().getFirst().name());
        assertTrue(sourceRow.directConsumers().isEmpty());
    }
}
