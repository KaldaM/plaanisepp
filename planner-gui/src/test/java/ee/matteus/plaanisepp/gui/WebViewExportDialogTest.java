package ee.matteus.plaanisepp.gui;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class WebViewExportDialogTest {
    @Test void defaultZipNameUsesPlanNameAndReplacesUnsafeCharacters() {
        assertEquals("veebivaade-Õhtune_plaan.zip", WebViewExportDialog.defaultFileName(" Õhtune plaan "));
        assertEquals("veebivaade-Telk_A_B__C_.zip", WebViewExportDialog.defaultFileName("Telk/A\\B:*C?"));
        assertEquals("veebivaade-Nimetu_plaan.zip", WebViewExportDialog.defaultFileName(" "));
    }
}
