package ee.matteus.plaanisepp.core.service;

import java.util.Arrays;
import java.util.List;

/** 16 × 16 desktop legend strokes. Equality with ObjectTypeIcon is regression tested in GUI. */
public enum WebViewLegendIcon {
    CABLE(new double[]{2,2,2,5,6,5,6,2}, new double[]{4,5,4,9,12,9,12,12}, new double[]{10,15,10,12,14,12,14,15}),
    FENCE(new double[]{2,2,2,14}, new double[]{8,2,8,14}, new double[]{14,2,14,14}, new double[]{2,5,14,5}, new double[]{2,11,14,11}),
    LINE(new double[]{2,13,7,4,14,9}),
    AREA(new double[]{2,4,10,2,14,9,9,14,2,11,2,4}),
    TENT(new double[]{1,13,8,2,15,13,1,13}, new double[]{5,13,8,7,11,13}),
    POWER(new double[]{9,1,3,9,8,9,6,15,13,6,8,6,9,1}),
    DISTRIBUTION(new double[]{9,1,3,9,8,9,6,15,13,6,8,6,9,1}, new double[]{1,1,1,15}, new double[]{15,1,15,15}),
    TEXT(new double[]{2,3,14,3}, new double[]{8,3,8,14}, new double[]{5,14,11,14}),
    CIRCLE(new double[]{8,2,12,3,14,8,12,13,8,14,4,13,2,8,4,3,8,2}),
    RECTANGLE(new double[]{2,3,14,3,14,13,2,13,2,3}),
    MUSIC(new double[]{5,12,5,3,13,1,13,10}, new double[]{5,12,3,11,1,13,3,14,5,12}, new double[]{13,10,11,9,9,11,11,12,13,10}),
    MARKER(new double[]{8,15,2,7,3,3,8,1,13,3,14,7,8,15});

    private final List<List<Double>> strokes;
    WebViewLegendIcon(double[]... strokes) {
        this.strokes = Arrays.stream(strokes).map(s -> Arrays.stream(s).boxed().toList()).toList();
    }
    public List<List<Double>> strokes() { return strokes; }
}
