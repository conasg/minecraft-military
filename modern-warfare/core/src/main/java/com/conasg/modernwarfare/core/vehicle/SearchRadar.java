package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sensing.NoseRadar;

/**
 * A radar on an arm at the back of a turret, which turns all the way round. The arm folds backwards while it is off. Must
 * match the model.
 *
 * @param foot what the arm folds about, from the turret's ring
 * @param arm  from there to the middle of the antenna
 * @param sees how far it sees
 */
public record SearchRadar(Vec3 foot, double arm, NoseRadar.Spec sees) {

    /** How far back the arm lies when it is folded, in degrees. */
    public static final double FOLDED = 104;
    /** Ticks to raise or fold it. */
    public static final double RISES = 40;
    /** Degrees the antenna turns in a tick. */
    public static final double SPIN = 18;
}
