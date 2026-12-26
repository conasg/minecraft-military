package com.conasg.modernwarfare.core.intercept;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;

/** What one press of the button throws out of an aircraft: a few clouds in quick succession, left and right in turn. */
public final class DecoySalvo {

    public static final int CLOUDS = 4;
    public static final int TICKS_BETWEEN = 4;
    private static final double SIDEWAYS = 11;
    private static final double BACK = 3;
    private static final double DOWN = 3;

    private int left;
    private int wait;

    public void start() {
        left = CLOUDS;
        wait = 0;
    }

    /** Call each tick. @return whether to throw one now */
    public boolean tick() {
        if (left == 0 || wait-- > 0) {
            return false;
        }
        left--;
        wait = TICKS_BETWEEN - 1;
        return true;
    }

    /** 1 for the left side of the aircraft, -1 for the right, of the cloud that {@link #tick} just asked for. */
    public int side() {
        return left % 2 == 0 ? 1 : -1;
    }

    /**
     * How fast a cloud flies at first. It keeps the aircraft's own speed and the air then stops it, so for a second it is
     * still near.
     */
    public static Vec3 velocity(Quat rotation, Vec3 aircraft, int side) {
        return aircraft.add(rotation.rotate(new Vec3(side * SIDEWAYS, -DOWN, -BACK)));
    }
}
