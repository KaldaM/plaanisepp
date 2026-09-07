package ee.matteus.plaanisepp.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MapScaleBarCalculatorTest {
    @Test
    void choosesReadableMetricDistanceForCurrentMapZoom() {
        var bar = MapScaleBarCalculator.calculate(2.0, 1.0, 110);

        assertEquals(100.0, bar.widthPixels());
        assertEquals("50 m", bar.label());
    }

    @Test
    void formatsLargeDistancesInKilometres() {
        var bar = MapScaleBarCalculator.calculate(0.01, 1.0, 110);

        assertEquals(100.0, bar.widthPixels());
        assertEquals("10 km", bar.label());
    }
}
