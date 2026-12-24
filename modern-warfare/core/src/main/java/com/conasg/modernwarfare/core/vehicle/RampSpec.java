package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * A door at the back that folds down.
 *
 * @param hinge   its bottom edge
 * @param opens   how far it turns, in degrees
 * @param seconds how long that takes
 */
public record RampSpec(Vec3 hinge, double opens, double seconds) {
}
