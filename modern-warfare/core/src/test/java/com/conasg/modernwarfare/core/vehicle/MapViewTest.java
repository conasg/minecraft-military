package com.conasg.modernwarfare.core.vehicle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import java.util.List;

class MapViewTest {

    private static MapView facing(double x, double z) {
        return MapView.of(100, 50, Math.atan2(x, z), 8, 0.1);
    }

    private static void at(double right, double up, MapView.Spot spot) {
        assertEquals(right, spot.right(), 1e-9);
        assertEquals(up, spot.up(), 1e-9);
    }

    @Test
    void whatLiesAheadIsAtTheTop() {
        at(0, 1, facing(0, -1).spot(100, 40));
        at(0, 1, facing(1, 0).spot(110, 50));
        at(0, 1, facing(-1, 0).spot(90, 50));
        // Going north, east is to the right. Going east, south is.
        at(1, 0, facing(0, -1).spot(110, 50));
        at(1, 0, facing(1, 0).spot(100, 60));
    }

    @Test
    void northIsMarkedOnTheEdge() {
        at(0, 7, facing(0, -1).north(1));
        at(-7, 0, facing(1, 0).north(1));
        at(0, -7, facing(0, 1).north(1));
        MapView.Spot corner = facing(1, -1).north(1);
        at(-7, 7, corner);
    }

    @Test
    void theLandFillsTheMapWhicheverWayItIsTurned() {
        for (int degrees = 0; degrees < 360; degrees += 7) {
            MapView view = MapView.of(3.3, -7.1, Math.toRadians(degrees), 8, 0.1);
            double area = 0;
            for (int i = -30; i < 30; i++) {
                for (int j = -30; j < 30; j++) {
                    List<MapView.Spot> shape = view.square(i * 5, j * 5, 5);
                    assertTrue(shape.stream().allMatch(s -> Math.abs(s.right()) < 8 + 1e-9 && Math.abs(s.up()) < 8 + 1e-9), "off the edge");
                    area += area(shape);
                }
            }
            assertEquals(256, area, 1e-6, "turned by " + degrees);
        }
    }

    private static double area(List<MapView.Spot> shape) {
        double twice = 0;
        for (int i = 0; i < shape.size(); i++) {
            MapView.Spot a = shape.get(i);
            MapView.Spot b = shape.get((i + 1) % shape.size());
            twice += a.right() * b.up() - b.right() * a.up();
        }
        return twice / 2; // against the clock, or the game would not draw it
    }
}
