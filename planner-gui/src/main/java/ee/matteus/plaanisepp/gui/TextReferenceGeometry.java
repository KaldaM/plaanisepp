package ee.matteus.plaanisepp.gui;

import javafx.geometry.Point2D;
import javafx.scene.layout.Region;
import javafx.scene.shape.Line;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.Shape;

/** Map-space geometry; clipping is independent of the text background opacity. */
final class TextReferenceGeometry {
    private TextReferenceGeometry() {}

    static void update(Line line, Region textBox, Point2D source) {
        Point2D center = textBox.localToParent(textBox.getWidth() / 2, textBox.getHeight() / 2);
        line.setStartX(center.getX());
        line.setStartY(center.getY());
        line.setEndX(source.getX());
        line.setEndY(source.getY());
        Polygon outline = new Polygon();
        for (Point2D corner : new Point2D[]{new Point2D(0, 0), new Point2D(textBox.getWidth(), 0),
                new Point2D(textBox.getWidth(), textBox.getHeight()), new Point2D(0, textBox.getHeight())}) {
            Point2D point = textBox.localToParent(corner);
            outline.getPoints().addAll(point.getX(), point.getY());
        }
        double padding = Math.max(2, line.getStrokeWidth() * 2);
        Rectangle extent = new Rectangle(Math.min(center.getX(), source.getX()) - padding,
                Math.min(center.getY(), source.getY()) - padding,
                Math.abs(center.getX() - source.getX()) + padding * 2,
                Math.abs(center.getY() - source.getY()) + padding * 2);
        line.setClip(Shape.subtract(extent, outline));
    }
}
