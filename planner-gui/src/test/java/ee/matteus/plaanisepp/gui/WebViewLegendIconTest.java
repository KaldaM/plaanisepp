package ee.matteus.plaanisepp.gui;

import ee.matteus.plaanisepp.core.service.WebViewLegendIcon;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import static org.junit.jupiter.api.Assertions.assertEquals;

class WebViewLegendIconTest {
    @Test void webLegendUsesExactlyTheDesktopIconStrokes() {
        for (var icon : ObjectTypeIcon.values()) {
            assertEquals(Arrays.stream(icon.strokes).map(s -> Arrays.stream(s).boxed().toList()).toList(),
                    WebViewLegendIcon.valueOf(icon.name()).strokes(), icon.name());
        }
    }
}
