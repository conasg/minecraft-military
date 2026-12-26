package com.conasg.modernwarfare.core.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MapTurnTest {

    @Test
    void whatSomebodyLooksAtIsAtTheTop() {
        for (int yaw = -400; yaw <= 400; yaw += 5) {
            MapTurn turn = MapTurn.ahead(yaw);
            double x = -Math.sin(Math.toRadians(yaw));
            double z = Math.cos(Math.toRadians(yaw));
            assertEquals(0, turn.right(x, z), 1e-9, "yaw " + yaw);
            assertEquals(-1, turn.down(x, z), 1e-9, "yaw " + yaw);
            // And what is to their right is to the right
            assertEquals(1, turn.right(-z, x), 1e-9, "yaw " + yaw);
        }
    }

    @Test
    void northUpChangesNothing() {
        assertEquals(3, MapTurn.NORTH_UP.right(3, 4));
        assertEquals(4, MapTurn.NORTH_UP.down(3, 4));
        assertTrue(MapTurn.NORTH_UP.isSquare());
    }

    @Test
    void quarterTurnsAreExact() {
        assertEquals(4, MapTurn.up(90).right(3, 4));
        assertEquals(-3, MapTurn.up(90).down(3, 4));
        assertEquals(-4, MapTurn.up(-90).right(3, 4));
        assertEquals(3, MapTurn.up(270).down(3, 4));
        assertTrue(MapTurn.up(180).isSquare());
        assertFalse(MapTurn.up(45).isSquare());
    }

    @Test
    void thereAndBack() {
        for (int degrees = 0; degrees < 360; degrees += 11) {
            MapTurn turn = MapTurn.up(degrees);
            double right = turn.right(12, -7);
            double down = turn.down(12, -7);
            assertEquals(12, turn.east(right, down), 1e-9);
            assertEquals(-7, turn.south(right, down), 1e-9);
        }
    }
}
