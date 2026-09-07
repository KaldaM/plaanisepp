package ee.matteus.plaanisepp.gui;

final class MapScaleBarCalculator {
    private MapScaleBarCalculator() {
    }

    static ScaleBar calculate(double pixelsPerMeter, double zoom, double targetWidthPixels) {
        double pixelsPerScreenMeter = Math.max(pixelsPerMeter * zoom, 0.000001);
        double rawMeters = targetWidthPixels / pixelsPerScreenMeter;
        double power = Math.pow(10, Math.floor(Math.log10(Math.max(rawMeters, 0.000001))));
        double normalized = rawMeters / power;
        double meters = (normalized >= 5 ? 5 : normalized >= 2 ? 2 : 1) * power;
        String label = meters >= 1000
                ? format(meters / 1000) + " km"
                : format(meters) + " m";
        return new ScaleBar(meters * pixelsPerScreenMeter, label);
    }

    private static String format(double value) {
        if (value == Math.rint(value)) {
            return Long.toString(Math.round(value));
        }
        return Double.toString(value);
    }

    record ScaleBar(double widthPixels, String label) {
    }
}
