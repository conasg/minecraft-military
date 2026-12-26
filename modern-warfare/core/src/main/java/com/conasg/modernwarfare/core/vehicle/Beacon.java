package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * A small lamp that shows others where an aircraft is and which way it goes.
 *
 * @param at     where it is, in the vehicle's space
 * @param colour red, green and blue, a byte each
 * @param every  seconds between flashes, or 0 if it shines all the time
 * @param twice  whether it flashes twice each time
 */
public record Beacon(Vec3 at, int colour, double every, boolean twice) {

    private static final int RED = 0xFF3020;
    private static final int GREEN = 0x30FF70;
    private static final int WHITE = 0xFFFFFF;

    /** As on every aircraft: red on the left, green on the right, white behind. */
    static Beacon left(Vec3 at) {
        return new Beacon(at, RED, 0, false);
    }

    static Beacon right(Vec3 at) {
        return new Beacon(at, GREEN, 0, false);
    }

    static Beacon tail(Vec3 at) {
        return new Beacon(at, WHITE, 0, false);
    }

    static Beacon strobe(Vec3 at) {
        return new Beacon(at, WHITE, 1.3, true);
    }

    static Beacon flashing(Vec3 at) {
        return new Beacon(at, RED, 1.0, false);
    }
}
