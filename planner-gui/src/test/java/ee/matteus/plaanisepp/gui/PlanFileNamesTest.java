package ee.matteus.plaanisepp.gui;

import org.junit.jupiter.api.Test;

import java.io.File;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class PlanFileNamesTest {
    @Test
    void suggestsPlanNameWithoutPathSeparatorsOrRepeatedExtension() {
        assertEquals("Öölaulupidu.pplan", PlanFileNames.suggestedName(" Öölaulupidu "));
        assertEquals("A_B.pplan", PlanFileNames.suggestedName("A/B.pplan"));
        assertEquals("Plaan.pplan", PlanFileNames.suggestedName("  "));
    }

    @Test
    void addsPlanExtensionWhenItIsMissing() {
        File selectedFile = new File("plaan");

        assertEquals("plaan.pplan", PlanFileNames.ensurePlanExtension(selectedFile).getName());
    }

    @Test
    void replacesZipExtensionWithPlanExtension() {
        File selectedFile = new File("plaan.zip");

        assertEquals("plaan.pplan", PlanFileNames.ensurePlanExtension(selectedFile).getName());
    }

    @Test
    void keepsExistingPlanExtensionCaseInsensitively() {
        File selectedFile = new File("plaan.PPLAN");

        assertSame(selectedFile, PlanFileNames.ensurePlanExtension(selectedFile));
    }
}
