package com.conasg.modernwarfare.core.flare;

import java.util.function.IntPredicate;

/**
 * What of one column of blocks can throw a shadow: a roof, the air below it and the ground below that. A thick roof counts as
 * solid all the way down, and so does whatever lies below the first floor.
 *
 * @param top   the height of the upper side of the highest block that stops light
 * @param thick how many blocks the roof is thick, or {@link #SOLID}
 * @param gap   how many blocks of air are below it
 */
public record Roof(int top, int thick, int gap) {

    public static final int SOLID = 255;
    /** Nothing that somebody walks under is thicker. */
    static final int THICKEST = 8;
    /** Glass and water let light through, but nobody looks deeper than this. */
    static final int DEEPEST = 48;

    /**
     * @param highest the highest block that could stop light
     * @param lowest  the lowest block of the world
     * @param stops   whether the block at a height stops light
     */
    public static Roof of(int highest, int lowest, IntPredicate stops) {
        int y = highest;
        while (y >= lowest && highest - y < DEEPEST && !stops.test(y)) {
            y--;
        }
        int top = y + 1;
        while (y >= lowest && top - y <= THICKEST + 1 && stops.test(y)) {
            y--;
        }
        int thick = top - 1 - y;
        if (thick == 0 || thick > THICKEST || y < lowest) {
            return new Roof(top, SOLID, 0);
        }
        int under = y + 1;
        while (y >= lowest && under - y <= DEEPEST && !stops.test(y)) {
            y--;
        }
        return new Roof(top, thick, under - 1 - y);
    }

    /** The height of the underside, or far below everything. */
    public int under() {
        return thick == SOLID ? Integer.MIN_VALUE : top - thick;
    }

    /** The height of what is below the air. */
    public int floor() {
        return thick == SOLID ? top : under() - gap;
    }
}
