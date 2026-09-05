package ee.matteus.plaanisepp.gui;

import javafx.geometry.Point2D;
import javafx.scene.layout.Pane;
import javafx.scene.shape.Line;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TextReferenceGeometryTest {
    @Test void centerIsGeometricOriginButInteriorIsClippedAtEveryRotationAndSize() {
        for (double angle : new double[]{0, 30, 90, 135, 270}) {
            for (double size : new double[]{.25, 1, 4}) {
                Pane box = new Pane();
                box.resize(120 * size, 50 * size);
                box.setLayoutX(100); box.setLayoutY(90);
                box.setTranslateX(17); box.setTranslateY(-8);
                box.setRotate(angle);
                Line line = new Line();
                Point2D source = new Point2D(-100, -200);
                TextReferenceGeometry.update(line, box, source);
                Point2D center = box.localToParent(box.getWidth()/2, box.getHeight()/2);
                assertEquals(center.getX(), line.getStartX(), .001);
                assertEquals(center.getY(), line.getStartY(), .001);
                assertFalse(line.getClip().contains(center));
                assertTrue(line.getClip().contains(source));
                assertEquals(source.getX(), line.getEndX());
            }
        }
    }
}
